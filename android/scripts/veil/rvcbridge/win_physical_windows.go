//go:build windows

package rvcbridge

import (
	"context"
	"fmt"
	"math/bits"
	"net"
	"strings"
	"sync"
	"syscall"
	"time"
	"unsafe"

	"golang.org/x/sys/windows"

	"github.com/redstone-md/veil/core/internal/outbound"
	"github.com/redstone-md/veil/core/internal/transport"
)

const (
	ipUnicastIf   = 31 // IPPROTO_IP -> IP_UNICAST_IF
	ipv6UnicastIf = 31 // IPPROTO_IPV6 -> IPV6_UNICAST_IF
)

var (
	iphlpapi               = windows.NewLazySystemDLL("iphlpapi.dll")
	procConvertAliasToLuid = iphlpapi.NewProc("ConvertInterfaceAliasToLuid")
	outerControlMu         sync.Mutex
	installedAdapter       string

	ifCacheMu sync.Mutex
	ifCache   = map[uint16]cachedRoute{}
)

type cachedRoute struct {
	adapter string
	index   uint32
	expiry  time.Time
}

func cachedPhysicalInterface(family uint16, adapterName string, force bool) (uint32, error) {
	now := time.Now()
	if !force {
		ifCacheMu.Lock()
		c, ok := ifCache[family]
		ifCacheMu.Unlock()
		if ok && c.adapter == adapterName && now.Before(c.expiry) {
			return c.index, nil
		}
	}
	index, err := defaultRouteInterface(family, adapterLUID(adapterName))
	if err != nil {
		return 0, err
	}
	ifCacheMu.Lock()
	ifCache[family] = cachedRoute{adapter: adapterName, index: index, expiry: now.Add(5 * time.Second)}
	ifCacheMu.Unlock()
	return index, nil
}

func setupWindowsBypass(adapterName string) outbound.DialFunc {
	outerControlMu.Lock()
	defer outerControlMu.Unlock()
	if adapterName != "" && installedAdapter != adapterName {
		installedAdapter = adapterName
		transport.OuterControl = func(network, _ string, c syscall.RawConn) error {
			return bindToPhysical(network, adapterName, c)
		}
	}
	return func(ctx context.Context, network, address string) (net.Conn, error) {
		d := net.Dialer{
			Control: func(netName, _ string, c syscall.RawConn) error {
				return bindToPhysical(netName, adapterName, c)
			},
		}
		return d.DialContext(ctx, network, address)
	}
}

func adapterLUID(adapterName string) uint64 {
	if adapterName == "" || procConvertAliasToLuid.Find() != nil {
		return 0
	}
	alias, err := windows.UTF16PtrFromString(adapterName)
	if err != nil {
		return 0
	}
	var luid uint64
	r1, _, _ := procConvertAliasToLuid.Call(
		uintptr(unsafe.Pointer(alias)),
		uintptr(unsafe.Pointer(&luid)),
	)
	if r1 != 0 {
		return 0
	}
	return luid
}

func bindToPhysical(network, adapterName string, rc syscall.RawConn) error {
	family, level, opt := uint16(windows.AF_INET6), windows.IPPROTO_IPV6, ipv6UnicastIf
	if strings.HasSuffix(network, "4") {
		family, level, opt = windows.AF_INET, windows.IPPROTO_IP, ipUnicastIf
	}
	setSockOpt := func(forceRefresh bool) error {
		index, err := cachedPhysicalInterface(family, adapterName, forceRefresh)
		if err != nil {
			return fmt.Errorf("veil physical bind %s: %w", network, err)
		}
		value := int(index)
		if family == windows.AF_INET {
			value = int(bits.ReverseBytes32(index))
		}
		var serr error
		if err := rc.Control(func(fd uintptr) {
			serr = windows.SetsockoptInt(windows.Handle(fd), level, opt, value)
		}); err != nil {
			return err
		}
		return serr
	}
	if err := setSockOpt(false); err != nil {
		return setSockOpt(true)
	}
	return nil
}

func defaultRouteInterface(family uint16, skipLUID uint64) (uint32, error) {
	var table *windows.MibIpForwardTable2
	if err := windows.GetIpForwardTable2(family, &table); err != nil {
		return 0, err
	}
	defer windows.FreeMibTable(unsafe.Pointer(table))

	var best uint32
	var bestMetric uint32
	found := false
	for _, route := range table.Rows() {
		if route.DestinationPrefix.PrefixLength != 0 || (skipLUID != 0 && route.InterfaceLuid == skipLUID) {
			continue
		}
		iface := windows.MibIpInterfaceRow{Family: family, InterfaceLuid: route.InterfaceLuid}
		if windows.GetIpInterfaceEntry(&iface) != nil || iface.Connected == 0 {
			continue
		}
		if metric := route.Metric + iface.Metric; !found || metric < bestMetric {
			best, bestMetric, found = route.InterfaceIndex, metric, true
		}
	}
	if !found {
		return 0, fmt.Errorf("no default physical route for family %d", family)
	}
	return best, nil
}
