package device

import "time"

// RvcStats reads only the counters needed by the Android VPN service.
func (device *Device) RvcStats() (rx, tx uint64, lastHandshakeSeconds int64) {
	device.peers.RLock()
	defer device.peers.RUnlock()
	for _, peer := range device.peers.keyMap {
		rx += peer.rxBytes.Load()
		tx += peer.txBytes.Load()
		lastHandshakeSeconds = max(lastHandshakeSeconds, peer.lastHandshakeNano.Load()/int64(time.Second))
	}
	return
}
