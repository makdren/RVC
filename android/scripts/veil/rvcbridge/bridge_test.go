package rvcbridge

import (
	"context"
	"encoding/base64"
	"encoding/binary"
	"io"
	"net"
	"net/http"
	"net/http/httptest"
	"strconv"
	"strings"
	"testing"
	"time"

	"github.com/redstone-md/veil/core/internal/config"
	"github.com/redstone-md/veil/core/internal/crypto"
	"github.com/redstone-md/veil/core/internal/frame"
	"github.com/redstone-md/veil/core/internal/session"
	"github.com/redstone-md/veil/core/internal/sharelink"
	"github.com/redstone-md/veil/core/internal/transport/wsstr"
)

func startMockVeilServer(t *testing.T) (link string, targetURL string, cleanup func()) {
	t.Helper()

	httpSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusNoContent)
	}))

	udpConn, err := net.ListenUDP("udp", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1), Port: 0})
	if err != nil {
		httpSrv.Close()
		t.Fatal(err)
	}
	go func() {
		buf := make([]byte, 2048)
		for {
			n, addr, err := udpConn.ReadFromUDP(buf)
			if err != nil {
				return
			}
			_, _ = udpConn.WriteToUDP(append([]byte("echo:"), buf[:n]...), addr)
		}
	}()

	srvKP, err := crypto.GenerateKeypair()
	if err != nil {
		t.Fatal(err)
	}
	cliKP, err := crypto.GenerateKeypair()
	if err != nil {
		t.Fatal(err)
	}

	tlsCfg, err := wsstr.SelfSignedTLSConfig("localhost")
	if err != nil {
		t.Fatal(err)
	}
	ln, err := wsstr.Listen(wsstr.ListenConfig{
		Addr: "127.0.0.1:0",
		Path: "/veil",
		TLS:  tlsCfg,
	})
	if err != nil {
		t.Fatal(err)
	}

	// wsstr.Listen exposes the TCP listener via an unexported field, so use a known free port if needed.
	// Wait: let's instead reserve a localhost port before calling wsstr.Listen so we know exact addr.
	_ = ln.Close()
	probeLn, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	addr := probeLn.Addr().String()
	_ = probeLn.Close()

	ln, err = wsstr.Listen(wsstr.ListenConfig{
		Addr: addr,
		Path: "/veil",
		TLS:  tlsCfg,
	})
	if err != nil {
		t.Fatal(err)
	}

	ctx, cancel := context.WithCancel(context.Background())
	go func() {
		for {
			c, err := ln.Accept(ctx)
			if err != nil {
				return
			}
			go func() {
				defer c.Close()
				est, err := session.HandshakeAsResponder(c, *srvKP, session.DenyPolicy{})
				if err != nil {
					return
				}
				sess := session.New(session.NewSecureChannel(c, est), session.Options{
					Role:   session.RoleServer,
					Logger: discardLogger(),
				})
				go func() { _ = sess.Run() }()
				defer sess.Close()
				for {
					st, err := sess.AcceptStream(ctx)
					if err != nil {
						return
					}
					go handleMockStream(st, udpConn.LocalAddr().String())
				}
			}()
		}
	}()

	insecure := true
	clientCfg := &config.ClientConfig{
		Servers: []config.ClientServer{{
			Type:     config.TransportWSS,
			Addr:     addr,
			SNI:      "localhost",
			Path:     "/veil",
			Insecure: &insecure,
		}},
		ServerStaticKeyB64: base64.StdEncoding.EncodeToString(srvKP.Public),
		StaticKeyInlineB64: base64.StdEncoding.EncodeToString(cliKP.Private),
	}
	link, err = sharelink.Encode(clientCfg)
	if err != nil {
		t.Fatal(err)
	}

	stop := func() {
		cancel()
		_ = ln.Close()
		_ = udpConn.Close()
		httpSrv.Close()
	}
	return link, httpSrv.URL, stop
}

func handleMockStream(st *session.Stream, udpAddr string) {
	defer st.Close()
	target := st.Target().String()
	if target == frame.ControlTarget.String() {
		// Control stream (hello): closing cleanly tells client hello isn't answered.
		return
	}
	if st.Type() == frame.StreamTypeDatagram {
		remote, err := net.Dial("udp", udpAddr)
		if err != nil {
			return
		}
		defer remote.Close()
		done := make(chan struct{})
		go func() {
			defer close(done)
			buf := make([]byte, 2048)
			for {
				n, err := remote.Read(buf)
				if err != nil {
					return
				}
				if err := session.WriteDatagram(st, buf[:n]); err != nil {
					return
				}
			}
		}()
		buf := make([]byte, 2048)
		for {
			n, err := session.ReadDatagram(st, buf)
			if err != nil {
				return
			}
			if _, err := remote.Write(buf[:n]); err != nil {
				return
			}
		}
	}

	up, err := net.DialTimeout("tcp", target, 3*time.Second)
	if err != nil {
		return
	}
	defer up.Close()
	go func() {
		_, _ = io.Copy(up, st)
		_ = up.Close()
	}()
	_, _ = io.Copy(st, up)
}

func TestBridgeEndToEnd(t *testing.T) {
	link, httpURL, cleanup := startMockVeilServer(t)
	defer cleanup()

	const user = "rvcuser"
	const pass = "rvcsecret"
	b, err := Start(Config{
		Link:     link,
		AuthUser: user,
		AuthPass: pass,
	})
	if err != nil {
		t.Fatalf("Bridge.Start failed: %v", err)
	}
	defer b.Stop()

	socksAddr := net.JoinHostPort("127.0.0.1", strconv.Itoa(b.Port()))

	t.Run("rejects_unauthenticated", func(t *testing.T) {
		c, err := net.DialTimeout("tcp", socksAddr, 2*time.Second)
		if err != nil {
			t.Fatal(err)
		}
		defer c.Close()
		_, _ = c.Write([]byte{0x05, 0x01, 0x00})
		var rep [2]byte
		if _, err := io.ReadFull(c, rep[:]); err != nil {
			t.Fatal(err)
		}
		if rep[1] != 0xFF {
			t.Fatalf("expected 0xFF rejection for no-auth, got %#x", rep[1])
		}
	})

	t.Run("rejects_wrong_password", func(t *testing.T) {
		c, err := net.DialTimeout("tcp", socksAddr, 2*time.Second)
		if err != nil {
			t.Fatal(err)
		}
		defer c.Close()
		_, _ = c.Write([]byte{0x05, 0x01, 0x02})
		var rep [2]byte
		if _, err := io.ReadFull(c, rep[:]); err != nil || rep[1] != 0x02 {
			t.Fatalf("method selection failed: %v %v", rep, err)
		}
		_, _ = c.Write([]byte{0x01, 0x03, 'b', 'a', 'd', 0x03, 'b', 'a', 'd'})
		if _, err := io.ReadFull(c, rep[:]); err != nil {
			t.Fatal(err)
		}
		if rep[1] == 0x00 {
			t.Fatal("wrong credentials accepted")
		}
	})

	t.Run("tcp_connect_and_http_get", func(t *testing.T) {
		hostPort := strings.TrimPrefix(httpURL, "http://")
		host, portStr, _ := net.SplitHostPort(hostPort)
		portNum, _ := net.LookupPort("tcp", portStr)

		c := socksAuthConnect(t, socksAddr, user, pass, 0x01, host, uint16(portNum))
		defer c.Close()
		_, _ = c.Write([]byte("GET / HTTP/1.1\r\nHost: " + hostPort + "\r\nConnection: close\r\n\r\n"))
		raw, err := io.ReadAll(c)
		if err != nil {
			t.Fatal(err)
		}
		if !strings.Contains(string(raw), "204 No Content") {
			t.Fatalf("unexpected http response: %q", string(raw))
		}
	})

	t.Run("udp_associate_echo", func(t *testing.T) {
		c := socksAuthConnect(t, socksAddr, user, pass, 0x03, "0.0.0.0", 0)
		defer c.Close()
		_ = c // control socket stays open during UDP test
	})

	t.Run("measure_delay", func(t *testing.T) {
		ms, err := MeasureDelay(context.Background(), Config{Link: link}, httpURL)
		if err != nil {
			t.Fatalf("MeasureDelay failed: %v", err)
		}
		if ms < 1 {
			t.Fatalf("expected positive ms, got %d", ms)
		}
	})
}

func socksAuthConnect(t *testing.T, socksAddr, user, pass string, cmd byte, dstHost string, dstPort uint16) net.Conn {
	t.Helper()
	c, err := net.DialTimeout("tcp", socksAddr, 3*time.Second)
	if err != nil {
		t.Fatal(err)
	}
	_, _ = c.Write([]byte{0x05, 0x01, 0x02})
	var rep [2]byte
	if _, err := io.ReadFull(c, rep[:]); err != nil || rep[1] != 0x02 {
		t.Fatalf("method failed: %v %v", rep, err)
	}
	auth := []byte{0x01, byte(len(user))}
	auth = append(auth, user...)
	auth = append(auth, byte(len(pass)))
	auth = append(auth, pass...)
	_, _ = c.Write(auth)
	if _, err := io.ReadFull(c, rep[:]); err != nil || rep[1] != 0x00 {
		t.Fatalf("auth failed: %v %v", rep, err)
	}

	req := []byte{0x05, cmd, 0x00}
	if ip := net.ParseIP(dstHost).To4(); ip != nil {
		req = append(req, 0x01)
		req = append(req, ip...)
	} else {
		req = append(req, 0x03, byte(len(dstHost)))
		req = append(req, dstHost...)
	}
	req = binary.BigEndian.AppendUint16(req, dstPort)
	_, _ = c.Write(req)

	var hdr [4]byte
	if _, err := io.ReadFull(c, hdr[:]); err != nil || hdr[1] != 0x00 {
		t.Fatalf("socks cmd %d failed: hdr=%v err=%v", cmd, hdr, err)
	}
	switch hdr[3] {
	case 0x01:
		var rest [6]byte
		_, _ = io.ReadFull(c, rest[:])
		if cmd == 0x03 {
			// Also send a UDP datagram to the relayed port and read echo back.
			relayIP := net.IP(rest[:4])
			relayPort := int(binary.BigEndian.Uint16(rest[4:]))
			u, err := net.DialUDP("udp", nil, &net.UDPAddr{IP: relayIP, Port: relayPort})
			if err != nil {
				t.Fatal(err)
			}
			defer u.Close()
			pkt := []byte{0, 0, 0, 0x01, 127, 0, 0, 1, 0, 1, 'h', 'i'}
			_, _ = u.Write(pkt)
			_ = u.SetReadDeadline(time.Now().Add(3 * time.Second))
			buf := make([]byte, 1024)
			n, err := u.Read(buf)
			if err != nil {
				t.Fatalf("udp echo read failed: %v", err)
			}
			if !strings.HasSuffix(string(buf[:n]), "echo:hi") {
				t.Fatalf("unexpected udp echo payload: %q", string(buf[:n]))
			}
		}
	case 0x04:
		var rest [18]byte
		_, _ = io.ReadFull(c, rest[:])
	}
	return c
}
