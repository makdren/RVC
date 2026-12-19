package rvcbridge

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"log/slog"
	"net"
	"sync"
	"sync/atomic"
	"time"

	"github.com/redstone-md/veil/core/internal/buildinfo"
	"github.com/redstone-md/veil/core/internal/client"
	"github.com/redstone-md/veil/core/internal/config"
	"github.com/redstone-md/veil/core/internal/outbound"
	"github.com/redstone-md/veil/core/internal/sharelink"
)

const connectTimeout = 15 * time.Second

// Config configures a local authenticated SOCKS5 bridge backed by a Veil VWP/1 client.
type Config struct {
	Link           string
	NodeID         string
	DeviceID       string
	DeviceName     string
	AuthUser       string
	AuthPass       string
	MobileLimits   bool
	WindowsAdapter string
}

// Bridge runs a Veil client bound to an ephemeral loopback SOCKS5 port.
type Bridge struct {
	cli     *client.Client
	cancel  context.CancelFunc
	ln      net.Listener
	port    int
	done    chan struct{}
	stopErr error

	mu          sync.Mutex
	connected   bool
	transport   string
	remote      string
	deviceLimit bool
	lastErr     string
	closed      atomic.Bool
}

// Version returns the embedded Veil core version string.
func Version() string {
	v := buildinfo.Version
	if v == "" || v == "dev" {
		if buildinfo.Commit != "" && buildinfo.Commit != "unknown" {
			short := buildinfo.Commit
			if len(short) > 7 {
				short = short[:7]
			}
			return "Veil " + short
		}
		return "Veil"
	}
	return "Veil " + v
}

func discardLogger() *slog.Logger {
	return slog.New(slog.NewTextHandler(io.Discard, &slog.HandlerOptions{Level: slog.Level(99)}))
}

func loadAndValidateConfig(link string) (*config.ClientConfig, error) {
	cfg, err := sharelink.Decode(link)
	if err != nil {
		return nil, err
	}
	if err := cfg.Validate(); err != nil {
		return nil, err
	}
	return cfg, nil
}

// Start brings up the Veil client and authenticated SOCKS5 listener, waiting until
// the Noise XK handshake completes or an error occurs.
func Start(cfg Config) (*Bridge, error) {
	parsed, err := loadAndValidateConfig(cfg.Link)
	if err != nil {
		return nil, fmt.Errorf("veil config: %w", err)
	}

	var directDial outbound.DialFunc
	if cfg.WindowsAdapter != "" {
		directDial = setupWindowsBypass(cfg.WindowsAdapter)
	}

	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		return nil, fmt.Errorf("veil socks5 listen: %w", err)
	}
	tcpAddr, ok := ln.Addr().(*net.TCPAddr)
	if !ok {
		_ = ln.Close()
		return nil, errors.New("veil socks5 listen: unexpected addr type")
	}

	ctx, cancel := context.WithCancel(context.Background())
	b := &Bridge{
		cancel: cancel,
		ln:     ln,
		port:   tcpAddr.Port,
		done:   make(chan struct{}),
	}

	connCh := make(chan struct{}, 1)
	limitCh := make(chan struct{}, 1)
	runErrCh := make(chan error, 1)

	listener := client.ListenerFunc(func(e client.Event) {
		b.mu.Lock()
		switch e.Type {
		case client.EventConnected:
			b.connected = true
			b.transport = e.Transport
			b.remote = e.Remote
			select {
			case connCh <- struct{}{}:
			default:
			}
		case client.EventDisconnected:
			b.connected = false
		case client.EventTransportSwitch:
			b.transport = e.Transport
			b.remote = e.Remote
		case client.EventDeviceLimit:
			b.deviceLimit = true
			b.lastErr = "Достигнут лимит устройств Veil"
			select {
			case limitCh <- struct{}{}:
			default:
			}
		case client.EventError:
			if e.Message != "" {
				b.lastErr = e.Message
			}
		}
		b.mu.Unlock()
	})

	cli := client.New(parsed, discardLogger(), listener)
	cli.DisableSOCKS5()
	if directDial != nil {
		cli.SetDirectDialer(directDial)
	}
	if cfg.NodeID != "" {
		cli.SetNodeChoice(client.NodeChoice{Node: cfg.NodeID})
	}
	if cfg.DeviceID != "" {
		cli.SetDevice(cfg.DeviceID, cfg.DeviceName)
	}
	if cfg.MobileLimits {
		cli.LimitReceive(4 << 20)
	}
	b.cli = cli

	go serveAuthSOCKS5(ctx, ln, cli, cfg.AuthUser, cfg.AuthPass)
	go func() {
		defer close(b.done)
		err := cli.Run(ctx)
		if err != nil && ctx.Err() == nil {
			b.stopErr = err
		}
		select {
		case runErrCh <- err:
		default:
		}
	}()

	timer := time.NewTimer(connectTimeout)
	defer timer.Stop()

	select {
	case <-connCh:
		if cfg.DeviceID == "" {
			return b, nil
		}
		// Give hello a brief window to catch immediate device-limit rejections on fast links.
		grace := time.NewTimer(60 * time.Millisecond)
		defer grace.Stop()
		select {
		case <-limitCh:
			b.Stop()
			return nil, errors.New("Достигнут лимит устройств Veil")
		case err := <-runErrCh:
			b.Stop()
			if err != nil {
				return nil, err
			}
			return nil, errors.New("Сессия Veil завершилась сразу после подключения")
		case <-grace.C:
			return b, nil
		}
	case err := <-runErrCh:
		b.Stop()
		if err != nil {
			return nil, err
		}
		msg := b.LastError()
		if msg == "" {
			msg = "Не удалось подключиться к серверу Veil"
		}
		return nil, errors.New(msg)
	case <-timer.C:
		msg := b.LastError()
		b.Stop()
		if msg != "" {
			return nil, fmt.Errorf("Сервер Veil не отвечает: %s", msg)
		}
		return nil, errors.New("Сервер Veil не отвечает")
	}
}

// Port returns the loopback SOCKS5 port bound by the bridge.
func (b *Bridge) Port() int {
	return b.port
}

// LastError returns the latest reported error text.
func (b *Bridge) LastError() string {
	b.mu.Lock()
	defer b.mu.Unlock()
	return b.lastErr
}

// StatusJSON returns a JSON snapshot combining Veil client metrics and bridge state.
func (b *Bridge) StatusJSON() string {
	m := b.cli.Snapshot()
	b.mu.Lock()
	tr := b.transport
	rem := b.remote
	devLimit := b.deviceLimit
	lastErr := b.lastErr
	b.mu.Unlock()
	if m.Transport == "" {
		m.Transport = tr
	}
	if m.Remote == "" {
		m.Remote = rem
	}
	payload := struct {
		client.Metrics
		Port        int    `json:"port"`
		DeviceLimit bool   `json:"device_limit,omitempty"`
		LastError   string `json:"last_error,omitempty"`
	}{
		Metrics:     m,
		Port:        b.port,
		DeviceLimit: m.DeviceLimit || devLimit,
		LastError:   lastErr,
	}
	raw, _ := json.Marshal(payload)
	return string(raw)
}

// Stop shuts down the SOCKS5 listener and the underlying Veil client.
func (b *Bridge) Stop() {
	if b == nil || !b.closed.CompareAndSwap(false, true) {
		return
	}
	if b.cancel != nil {
		b.cancel()
	}
	if b.ln != nil {
		_ = b.ln.Close()
	}
	if b.cli != nil {
		b.cli.Stop()
	}
	select {
	case <-b.done:
	case <-time.After(2 * time.Second):
	}
}
