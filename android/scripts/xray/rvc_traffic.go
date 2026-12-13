package libv2ray

import (
	"encoding/binary"
	"strings"

	corestats "github.com/xtls/xray-core/features/stats"
)

// QueryOutboundTrafficTotals resets the outbound counters and returns
// two little-endian int64s: bytes sent, then bytes received.
func (x *CoreController) QueryOutboundTrafficTotals() []byte {
	x.coreMutex.Lock()
	defer x.coreMutex.Unlock()
	if x.statsManager == nil {
		return nil
	}
	up, down := sumOutboundTraffic(x.statsManager)
	result := make([]byte, 16)
	binary.LittleEndian.PutUint64(result[:8], uint64(up))
	binary.LittleEndian.PutUint64(result[8:], uint64(down))
	return result
}

func sumOutboundTraffic(manager corestats.Manager) (up, down int64) {
	manager.VisitCounters(func(name string, counter corestats.Counter) bool {
		name, ok := strings.CutPrefix(name, "outbound>>>")
		if !ok {
			return true
		}
		_, name, ok = strings.Cut(name, ">>>")
		if !ok {
			return true
		}
		switch name {
		case "traffic>>>uplink":
			up += max(counter.Set(0), 0)
		case "traffic>>>downlink":
			down += max(counter.Set(0), 0)
		}
		return true
	})
	return
}
