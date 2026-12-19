package rvcbridge

import (
	"context"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"strconv"
	"time"

	"github.com/redstone-md/veil/core/internal/client"
	"github.com/redstone-md/veil/core/internal/crypto"
	"github.com/redstone-md/veil/core/internal/frame"
	"github.com/redstone-md/veil/core/internal/session"
)

const defaultTestURL = "https://www.gstatic.com/generate_204"

// MeasureDelay establishes a temporary Veil VWP/1 session and performs two HTTP GET
// requests (same 2-pass warm connection measurement as RVC's Xray delay probe).
func MeasureDelay(ctx context.Context, cfg Config, testURL string) (int64, error) {
	if testURL == "" {
		testURL = defaultTestURL
	}
	ctx, cancel := context.WithTimeout(ctx, 12*time.Second)
	defer cancel()
	if cfg.WindowsAdapter != "" {
		_ = setupWindowsBypass(cfg.WindowsAdapter)
	}

	parsed, err := loadAndValidateConfig(cfg.Link)
	if err != nil {
		return -1, err
	}
	staticKP, err := client.LoadStaticKey(parsed)
	if err != nil {
		return -1, err
	}

	choice := client.NodeChoice{Node: cfg.NodeID}
	picker := client.NewNodePicker(parsed.NodeList(), choice, nil, nil)
	pickCtx, pickCancel := context.WithTimeout(ctx, 4*time.Second)
	node, err := picker.Next(pickCtx)
	pickCancel()
	if err != nil {
		return -1, err
	}

	serverPub, err := crypto.DecodePublicKey(node.ServerStaticKeyB64)
	if err != nil {
		return -1, err
	}
	logger := discardLogger()
	fb, err := client.BuildFallback(node.Servers, serverPub, logger)
	if err != nil {
		return -1, err
	}

	dialCtx, dialCancel := context.WithTimeout(ctx, 5*time.Second)
	conn, _, err := fb.Dial(dialCtx)
	dialCancel()
	if err != nil {
		return -1, err
	}
	defer conn.Close()

	var dev *session.Device
	if cfg.DeviceID != "" {
		dev = &session.Device{
			ID:   session.DeviceID(cfg.DeviceID, staticKP.Public),
			Name: cfg.DeviceName,
		}
	}

	est, err := client.Handshake(ctx, conn, staticKP, serverPub, 5*time.Second, dev)
	if err != nil {
		return -1, err
	}

	sess := session.New(session.NewSecureChannel(conn, est), session.Options{
		Role:      session.RoleClient,
		Logger:    logger,
		KeepAlive: -1,
	})
	go func() { _ = sess.Run() }()
	defer sess.Close()

	tr := &http.Transport{
		TLSHandshakeTimeout: 4 * time.Second,
		DisableCompression:  true,
		MaxIdleConns:        1,
		MaxIdleConnsPerHost: 1,
		ForceAttemptHTTP2:   false,
		DialContext: func(dctx context.Context, network, addr string) (net.Conn, error) {
			if network != "tcp" && network != "tcp4" && network != "tcp6" {
				return nil, fmt.Errorf("unsupported network %s", network)
			}
			host, portStr, err := net.SplitHostPort(addr)
			if err != nil {
				return nil, err
			}
			p, err := strconv.Atoi(portStr)
			if err != nil || p < 1 || p > 65535 {
				return nil, fmt.Errorf("invalid port %q", portStr)
			}
			var target frame.Address
			if ip := net.ParseIP(host); ip != nil {
				target = frame.Address{IP: ip, Port: uint16(p)}
			} else {
				target = frame.Address{Host: host, Port: uint16(p)}
			}
			st, err := sess.OpenStream(dctx, target)
			if err != nil {
				return nil, err
			}
			return streamConn{st}, nil
		},
	}
	defer tr.CloseIdleConnections()

	httpClient := &http.Client{Transport: tr, Timeout: 5 * time.Second}
	best := int64(-1)
	var lastErr error
	for i := 0; i < 2; i++ {
		req, err := http.NewRequestWithContext(ctx, http.MethodGet, testURL, nil)
		if err != nil {
			return -1, err
		}
		begin := time.Now()
		resp, err := httpClient.Do(req)
		if err != nil {
			lastErr = err
			if i == 0 {
				break
			}
			continue
		}
		_, _ = io.Copy(io.Discard, resp.Body)
		_ = resp.Body.Close()
		if resp.StatusCode != http.StatusOK && resp.StatusCode != http.StatusNoContent {
			lastErr = errors.New(resp.Status)
			continue
		}
		if d := max(time.Since(begin).Milliseconds(), 1); best < 0 || d < best {
			best = d
		}
	}
	if best < 0 {
		return -1, lastErr
	}
	return best, nil
}

type streamConn struct{ *session.Stream }

func (streamConn) LocalAddr() net.Addr  { return &net.TCPAddr{} }
func (streamConn) RemoteAddr() net.Addr { return &net.TCPAddr{} }
