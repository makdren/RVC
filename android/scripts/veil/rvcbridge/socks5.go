package rvcbridge

import (
	"context"
	"crypto/subtle"
	"encoding/binary"
	"errors"
	"fmt"
	"io"
	"net"
	"net/netip"
	"slices"
	"sync"
	"sync/atomic"
	"time"

	"github.com/redstone-md/veil/core/internal/bufpool"
	"github.com/redstone-md/veil/core/internal/client"
	"github.com/redstone-md/veil/core/internal/frame"
	"github.com/redstone-md/veil/core/internal/outbound"
	"github.com/redstone-md/veil/core/internal/relay"
	"github.com/redstone-md/veil/core/internal/session"
)

const (
	socks5Version    = 0x05
	socks5MethodNone = 0x00
	socks5MethodAuth = 0x02
	socks5MethodFail = 0xFF

	socks5AuthVersion = 0x01
	socks5AuthOK      = 0x00
	socks5AuthFail    = 0x01

	socks5CmdConnect  = 0x01
	socks5CmdUDPAssoc = 0x03

	socks5ATYPIPv4   = 0x01
	socks5ATYPDomain = 0x03
	socks5ATYPIPv6   = 0x04

	socks5RepSuccess        = 0x00
	socks5RepGeneralFailure = 0x01
	socks5RepConnRefused    = 0x05
	socks5RepCmdNotSupp     = 0x07
	socks5RepATYPNotSupp    = 0x08

	negotiationTimeout = 15 * time.Second
	waitSessionTimeout = 8 * time.Second
	udpFlowIdleTimeout = 90 * time.Second
)

func serveAuthSOCKS5(ctx context.Context, ln net.Listener, cli *client.Client, user, pass string) {
	go func() {
		<-ctx.Done()
		_ = ln.Close()
	}()
	for {
		conn, err := ln.Accept()
		if err != nil {
			return
		}
		if tc, ok := conn.(*net.TCPConn); ok {
			_ = tc.SetNoDelay(true)
		}
		go handleSocksConn(ctx, conn, cli, user, pass)
	}
}

func handleSocksConn(ctx context.Context, c net.Conn, cli *client.Client, user, pass string) {
	defer c.Close()
	_ = c.SetDeadline(time.Now().Add(negotiationTimeout))

	cmd, target, err := negotiate(c, user, pass)
	if err != nil {
		return
	}
	_ = c.SetDeadline(time.Time{})

	switch cmd {
	case socks5CmdConnect:
		handleConnect(ctx, c, cli, target)
	case socks5CmdUDPAssoc:
		handleUDPAssociate(ctx, c, cli)
	default:
		_ = writeReply(c, socks5RepCmdNotSupp)
	}
}

func negotiate(c net.Conn, wantUser, wantPass string) (byte, frame.Address, error) {
	var hdr [2]byte
	if _, err := io.ReadFull(c, hdr[:]); err != nil {
		return 0, frame.Address{}, err
	}
	if hdr[0] != socks5Version || hdr[1] == 0 {
		return 0, frame.Address{}, errors.New("invalid greeting")
	}
	var scratch [260]byte
	methods := scratch[:int(hdr[1])]
	if _, err := io.ReadFull(c, methods); err != nil {
		return 0, frame.Address{}, err
	}

	requireAuth := wantUser != "" || wantPass != ""
	chosen := byte(socks5MethodFail)
	if requireAuth {
		if slices.Contains(methods, socks5MethodAuth) {
			chosen = socks5MethodAuth
		}
	} else if slices.Contains(methods, socks5MethodNone) {
		chosen = socks5MethodNone
	}
	if chosen == socks5MethodFail {
		_, _ = c.Write([]byte{socks5Version, socks5MethodFail})
		return 0, frame.Address{}, errors.New("no acceptable auth method")
	}
	if _, err := c.Write([]byte{socks5Version, chosen}); err != nil {
		return 0, frame.Address{}, err
	}

	if requireAuth {
		if err := verifyUserPass(c, wantUser, wantPass); err != nil {
			return 0, frame.Address{}, err
		}
	}

	var req [4]byte
	if _, err := io.ReadFull(c, req[:]); err != nil {
		return 0, frame.Address{}, err
	}
	if req[0] != socks5Version {
		return 0, frame.Address{}, errors.New("bad request version")
	}
	if req[1] != socks5CmdConnect && req[1] != socks5CmdUDPAssoc {
		_ = writeReply(c, socks5RepCmdNotSupp)
		return 0, frame.Address{}, fmt.Errorf("unsupported command %d", req[1])
	}

	var target frame.Address
	switch req[3] {
	case socks5ATYPIPv4:
		b := scratch[:6]
		if _, err := io.ReadFull(c, b); err != nil {
			return 0, frame.Address{}, err
		}
		target.IP = net.IP(slices.Clone(b[:4]))
		target.Port = binary.BigEndian.Uint16(b[4:])
	case socks5ATYPIPv6:
		b := scratch[:18]
		if _, err := io.ReadFull(c, b); err != nil {
			return 0, frame.Address{}, err
		}
		target.IP = net.IP(slices.Clone(b[:16]))
		target.Port = binary.BigEndian.Uint16(b[16:])
	case socks5ATYPDomain:
		if _, err := io.ReadFull(c, scratch[:1]); err != nil {
			return 0, frame.Address{}, err
		}
		dlen := int(scratch[0])
		b := scratch[:dlen+2]
		if _, err := io.ReadFull(c, b); err != nil {
			return 0, frame.Address{}, err
		}
		target.Host = string(b[:dlen])
		target.Port = binary.BigEndian.Uint16(b[dlen:])
	default:
		_ = writeReply(c, socks5RepATYPNotSupp)
		return 0, frame.Address{}, fmt.Errorf("unsupported atyp %d", req[3])
	}
	return req[1], target, nil
}

func verifyUserPass(c net.Conn, wantUser, wantPass string) error {
	var vh [2]byte
	if _, err := io.ReadFull(c, vh[:]); err != nil {
		return err
	}
	if vh[0] != socks5AuthVersion {
		_, _ = c.Write([]byte{socks5AuthVersion, socks5AuthFail})
		return errors.New("unsupported auth version")
	}
	var userBuf [256]byte
	user := userBuf[:int(vh[1])]
	if _, err := io.ReadFull(c, user); err != nil {
		return err
	}
	var pl [1]byte
	if _, err := io.ReadFull(c, pl[:]); err != nil {
		return err
	}
	var passBuf [256]byte
	pass := passBuf[:int(pl[0])]
	if _, err := io.ReadFull(c, pass); err != nil {
		return err
	}
	uOK := subtle.ConstantTimeCompare(user, []byte(wantUser)) == 1
	pOK := subtle.ConstantTimeCompare(pass, []byte(wantPass)) == 1
	if !uOK || !pOK {
		_, _ = c.Write([]byte{socks5AuthVersion, socks5AuthFail})
		return errors.New("authentication failed")
	}
	_, err := c.Write([]byte{socks5AuthVersion, socks5AuthOK})
	return err
}

func handleConnect(ctx context.Context, c net.Conn, cli *client.Client, target frame.Address) {
	if r := cli.Router(); r != nil && r.Route(target).Direct {
		up, err := r.Dial(ctx, "tcp", target)
		if err != nil {
			_ = writeReply(c, socks5RepConnRefused)
			return
		}
		defer up.Close()
		stop := context.AfterFunc(ctx, func() {
			_ = c.Close()
			_ = up.Close()
		})
		defer stop()
		if err := writeReply(c, socks5RepSuccess); err != nil {
			return
		}
		splice(c, up)
		return
	}

	openCtx, cancel := context.WithTimeout(ctx, waitSessionTimeout)
	sess, err := cli.WaitSession(openCtx)
	cancel()
	if err != nil {
		_ = writeReply(c, socks5RepGeneralFailure)
		return
	}
	st, err := sess.OpenStream(ctx, target)
	if err != nil {
		_ = writeReply(c, socks5RepGeneralFailure)
		return
	}
	if err := writeReply(c, socks5RepSuccess); err != nil {
		_ = st.Close()
		return
	}
	tx := func(n int) bool { cli.AddTraffic(int64(n), 0); return true }
	rx := func(n int) bool { cli.AddTraffic(0, int64(n)); return true }
	relay.Pipe(st, c, tx, rx)
}

func handleUDPAssociate(ctx context.Context, c net.Conn, cli *client.Client) {
	udpRelay, err := net.ListenUDP("udp", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1), Port: 0})
	if err != nil {
		_ = writeReply(c, socks5RepGeneralFailure)
		return
	}
	defer func() { _ = udpRelay.Close() }()
	_ = udpRelay.SetReadBuffer(2 << 20)
	_ = udpRelay.SetWriteBuffer(2 << 20)

	bound := udpRelay.LocalAddr().(*net.UDPAddr)
	if err := writeReplyAddr(c, socks5RepSuccess, bound.IP, uint16(bound.Port)); err != nil {
		return
	}

	flows := newUDPMux(ctx, cli, udpRelay)
	defer flows.close()

	stop := context.AfterFunc(ctx, func() { _ = c.Close() })
	defer stop()
	go func() {
		defer func() { _ = udpRelay.Close() }()
		var buf [1]byte
		for {
			if _, err := c.Read(buf[:]); err != nil {
				return
			}
		}
	}()

	buf := bufpool.Get(64 * 1024)
	defer bufpool.Put(buf)
	for {
		n, src, err := udpRelay.ReadFromUDPAddrPort(buf)
		if err != nil {
			return
		}
		dstIP, dstHost, dstPort, payload, perr := decodeUDPPacketZeroAlloc(buf[:n])
		if perr != nil {
			continue
		}
		flows.send(src, dstIP, dstHost, dstPort, payload)
	}
}

type tunnelDatagrams struct{ *session.Stream }

func (t tunnelDatagrams) Read(p []byte) (int, error) { return session.ReadDatagram(t.Stream, p) }
func (t tunnelDatagrams) Write(p []byte) (int, error) {
	if err := session.WriteDatagram(t.Stream, p); err != nil {
		return 0, err
	}
	return len(p), nil
}

type udpFlowKey struct {
	src     netip.AddrPort
	dstIP   netip.Addr
	dstHost string
	dstPort uint16
}

type udpFlow struct {
	src    netip.AddrPort
	hdr    []byte
	conn   io.ReadWriteCloser
	tunnel bool
	last   atomic.Int64
}

func (f *udpFlow) touch() { f.last.Store(time.Now().UnixNano()) }

type udpMux struct {
	ctx   context.Context
	cli   *client.Client
	relay *net.UDPConn
	done  chan struct{}
	mu    sync.RWMutex
	flows map[udpFlowKey]*udpFlow
}

func newUDPMux(ctx context.Context, cli *client.Client, udpRelay *net.UDPConn) *udpMux {
	m := &udpMux{
		ctx:   ctx,
		cli:   cli,
		relay: udpRelay,
		done:  make(chan struct{}),
		flows: make(map[udpFlowKey]*udpFlow),
	}
	go m.sweep()
	return m
}

func (m *udpMux) send(src netip.AddrPort, dstIP netip.Addr, dstHost string, dstPort uint16, payload []byte) {
	key := udpFlowKey{src: src, dstIP: dstIP, dstHost: dstHost, dstPort: dstPort}
	m.mu.RLock()
	f, ok := m.flows[key]
	m.mu.RUnlock()

	if !ok {
		dst := frame.Address{Port: dstPort}
		if dstIP.IsValid() {
			dst.IP = net.IP(dstIP.AsSlice())
		} else {
			dst.Host = dstHost
		}
		var err error
		if f, err = m.open(src, dst); err != nil {
			return
		}
		m.mu.Lock()
		if existing, dup := m.flows[key]; dup {
			m.mu.Unlock()
			_ = f.conn.Close()
			f = existing
		} else {
			m.flows[key] = f
			m.mu.Unlock()
			go m.readLoop(key, f)
		}
	}

	if _, err := f.conn.Write(payload); err != nil {
		m.drop(key, f)
		return
	}
	f.touch()
	if f.tunnel {
		m.cli.AddTraffic(int64(len(payload)), 0)
	}
}

func (m *udpMux) open(src netip.AddrPort, dst frame.Address) (*udpFlow, error) {
	hdr, err := encodeUDPHeader(dst)
	if err != nil {
		return nil, err
	}
	f := &udpFlow{src: src, hdr: hdr}
	f.touch()
	if r := m.cli.Router(); r != nil && r.Route(dst).Direct {
		conn, err := r.Dial(m.ctx, "udp", dst)
		if err != nil {
			return nil, err
		}
		f.conn = conn
		return f, nil
	}
	openCtx, cancel := context.WithTimeout(m.ctx, waitSessionTimeout)
	sess, err := m.cli.WaitSession(openCtx)
	cancel()
	if err != nil {
		return nil, err
	}
	st, err := sess.OpenStreamWithType(m.ctx, dst, frame.StreamTypeDatagram)
	if err != nil {
		return nil, err
	}
	f.conn = tunnelDatagrams{st}
	f.tunnel = true
	return f, nil
}

func (m *udpMux) readLoop(key udpFlowKey, f *udpFlow) {
	defer m.drop(key, f)
	hlen := len(f.hdr)
	pkt := bufpool.Get(hlen + session.MaxDatagramSize)
	defer bufpool.Put(pkt)
	copy(pkt[:hlen], f.hdr)
	for {
		n, err := f.conn.Read(pkt[hlen:])
		if err != nil {
			return
		}
		if _, err := m.relay.WriteToUDPAddrPort(pkt[:hlen+n], f.src); err != nil {
			return
		}
		f.touch()
		if f.tunnel {
			m.cli.AddTraffic(0, int64(n))
		}
	}
}

func (m *udpMux) sweep() {
	t := time.NewTicker(udpFlowIdleTimeout / 3)
	defer t.Stop()
	for {
		select {
		case <-m.done:
			return
		case now := <-t.C:
			cutoff := now.Add(-udpFlowIdleTimeout).UnixNano()
			m.mu.Lock()
			for k, f := range m.flows {
				if f.last.Load() < cutoff {
					delete(m.flows, k)
					_ = f.conn.Close()
				}
			}
			m.mu.Unlock()
		}
	}
}

func (m *udpMux) drop(key udpFlowKey, f *udpFlow) {
	m.mu.Lock()
	if m.flows[key] == f {
		delete(m.flows, key)
	}
	m.mu.Unlock()
	_ = f.conn.Close()
}

func (m *udpMux) close() {
	close(m.done)
	m.mu.Lock()
	flows := m.flows
	m.flows = make(map[udpFlowKey]*udpFlow)
	m.mu.Unlock()
	for _, f := range flows {
		_ = f.conn.Close()
	}
}

func writeReply(c net.Conn, rep byte) error {
	_, err := c.Write([]byte{socks5Version, rep, 0x00, socks5ATYPIPv4, 0, 0, 0, 0, 0, 0})
	return err
}

func writeReplyAddr(c net.Conn, rep byte, ip net.IP, port uint16) error {
	v4 := ip.To4()
	atyp := byte(socks5ATYPIPv6)
	addrBytes := ip.To16()
	if v4 != nil {
		atyp = socks5ATYPIPv4
		addrBytes = v4
	}
	out := make([]byte, 0, 4+len(addrBytes)+2)
	out = append(out, socks5Version, rep, 0x00, atyp)
	out = append(out, addrBytes...)
	out = binary.BigEndian.AppendUint16(out, port)
	_, err := c.Write(out)
	return err
}

func decodeUDPPacketZeroAlloc(b []byte) (netip.Addr, string, uint16, []byte, error) {
	if len(b) < 4 || b[2] != 0 {
		return netip.Addr{}, "", 0, nil, errors.New("invalid udp packet")
	}
	off := 4
	switch b[3] {
	case socks5ATYPIPv4:
		if len(b) < off+6 {
			return netip.Addr{}, "", 0, nil, errors.New("ipv4 truncated")
		}
		ip := netip.AddrFrom4([4]byte(b[off : off+4]))
		port := binary.BigEndian.Uint16(b[off+4 : off+6])
		return ip, "", port, b[off+6:], nil
	case socks5ATYPIPv6:
		if len(b) < off+18 {
			return netip.Addr{}, "", 0, nil, errors.New("ipv6 truncated")
		}
		ip := netip.AddrFrom16([16]byte(b[off : off+16]))
		port := binary.BigEndian.Uint16(b[off+16 : off+18])
		return ip, "", port, b[off+18:], nil
	case socks5ATYPDomain:
		if len(b) < off+1 {
			return netip.Addr{}, "", 0, nil, errors.New("domain len missing")
		}
		dlen := int(b[off])
		off++
		if len(b) < off+dlen+2 {
			return netip.Addr{}, "", 0, nil, errors.New("domain truncated")
		}
		host := string(b[off : off+dlen])
		port := binary.BigEndian.Uint16(b[off+dlen : off+dlen+2])
		return netip.Addr{}, host, port, b[off+dlen+2:], nil
	default:
		return netip.Addr{}, "", 0, nil, errors.New("unknown atyp")
	}
}

func encodeUDPHeader(src frame.Address) ([]byte, error) {
	out := make([]byte, 0, 22)
	out = append(out, 0, 0, 0)
	if src.IP != nil && src.IP.To4() != nil {
		out = append(out, socks5ATYPIPv4)
		out = append(out, src.IP.To4()...)
	} else if src.IP != nil {
		out = append(out, socks5ATYPIPv6)
		out = append(out, src.IP.To16()...)
	} else if src.Host != "" {
		if len(src.Host) > 255 {
			return nil, errors.New("hostname too long")
		}
		out = append(out, socks5ATYPDomain, byte(len(src.Host)))
		out = append(out, src.Host...)
	} else {
		return nil, errors.New("empty source")
	}
	return binary.BigEndian.AppendUint16(out, src.Port), nil
}

func splice(a, b net.Conn) {
	done := make(chan struct{})
	go func() {
		copyHalf(b, a)
		close(done)
	}()
	copyHalf(a, b)
	<-done
}

func copyHalf(dst, src net.Conn) {
	if _, err := io.Copy(dst, src); err != nil {
		_ = dst.Close()
		_ = src.Close()
		return
	}
	if cw, ok := dst.(interface{ CloseWrite() error }); ok {
		_ = cw.CloseWrite()
		return
	}
	_ = dst.Close()
}

// Keep unused import check satisfied if outbound types evolve.
var _ outbound.DialFunc = nil
