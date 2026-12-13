package device

import (
	"strings"
	"testing"
	"time"
)

func statsFixture() *Device {
	d := new(Device)
	first, second := new(Peer), new(Peer)
	first.rxBytes.Store(7211)
	first.txBytes.Store(716)
	first.lastHandshakeNano.Store(1450 * int64(time.Second))
	second.rxBytes.Store(1387)
	second.txBytes.Store(1218)
	second.lastHandshakeNano.Store(1420*int64(time.Second) + 100)
	d.peers.keyMap = map[NoisePublicKey]*Peer{{1}: first, {2}: second}
	return d
}

func TestRvcStats(t *testing.T) {
	d := new(Device)
	if rx, tx, last := d.RvcStats(); rx != 0 || tx != 0 || last != 0 {
		t.Fatalf("empty device returned %d, %d, %d", rx, tx, last)
	}

	d = statsFixture()
	if rx, tx, last := d.RvcStats(); rx != 8598 || tx != 1934 || last != 1450 {
		t.Fatalf("two peers returned %d, %d, %d", rx, tx, last)
	}
}

func BenchmarkRvcStats(b *testing.B) {
	d := statsFixture()
	b.ReportAllocs()
	for b.Loop() {
		d.RvcStats()
	}
}

func BenchmarkIpcGet(b *testing.B) {
	d := statsFixture()
	b.ReportAllocs()
	for b.Loop() {
		config, err := d.IpcGet()
		if err != nil || !strings.Contains(config, "rx_bytes=7211") {
			b.Fatal("unexpected configuration")
		}
	}
}
