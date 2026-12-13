package libv2ray

import (
	"context"
	"encoding/binary"
	"testing"

	appstats "github.com/xtls/xray-core/app/stats"
)

func TestQueryOutboundTrafficTotals(t *testing.T) {
	manager, err := appstats.NewManager(context.Background(), &appstats.Config{})
	if err != nil {
		t.Fatal(err)
	}
	ctrl := &CoreController{statsManager: manager}
	cases := map[string]int64{
		"outbound>>>proxy>>>traffic>>>uplink":   700,
		"outbound>>>direct>>>traffic>>>uplink":  200,
		"outbound>>>proxy>>>traffic>>>downlink": 1234,
		"inbound>>>tun>>>traffic>>>uplink":      9999,
	}
	for name, value := range cases {
		counter, err := manager.RegisterCounter(name)
		if err != nil {
			t.Fatal(err)
		}
		counter.Set(value)
	}
	got := ctrl.QueryOutboundTrafficTotals()
	if len(got) != 16 || binary.LittleEndian.Uint64(got[:8]) != 900 || binary.LittleEndian.Uint64(got[8:]) != 1234 {
		t.Fatalf("unexpected encoded totals: %v", got)
	}
	got = ctrl.QueryOutboundTrafficTotals()
	if binary.LittleEndian.Uint64(got[:8]) != 0 || binary.LittleEndian.Uint64(got[8:]) != 0 {
		t.Fatalf("counters were not reset: %v", got)
	}
	if got := manager.GetCounter("inbound>>>tun>>>traffic>>>uplink").Value(); got != 9999 {
		t.Fatalf("read modified inbound: %d", got)
	}
}
