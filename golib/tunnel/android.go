//go:build android

package tunnel

import (
	"net"
	"net/netip"
	"time"

	"tailscale.com/net/netmon"
)

// androidInterface is the name of the one interface the node sees.
const androidInterface = "android"

// Android 11 and later refuse app processes the netlink socket that Go uses to
// list network interfaces (golang/go#40569), and without a list netmon, and so
// the node, cannot start. The Tailscale app answers from Java, through
// ConnectivityManager; this embedder only needs the addresses that magicsock
// binds to and advertises, so one made-up interface carrying the outbound
// source addresses is enough. The kernel picks them when a UDP socket is
// dialled, which sends nothing and which an app may do.
func init() {
	netmon.RegisterInterfaceGetter(syntheticInterfaces)
	// With an interface list, netmon wants to know which one holds the default
	// route; /proc/net/route, its other source, is closed to apps as well.
	netmon.UpdateLastKnownDefaultRouteInterface(androidInterface)
}

func syntheticInterfaces() ([]netmon.Interface, error) {
	var addrs []net.Addr
	if ip, ok := outboundIP("udp4", "8.8.8.8:53"); ok {
		addrs = append(addrs, &net.IPNet{IP: ip.AsSlice(), Mask: net.CIDRMask(32, 32)})
	}
	if ip, ok := outboundIP("udp6", "[2001:4860:4860::8888]:53"); ok {
		addrs = append(addrs, &net.IPNet{IP: ip.AsSlice(), Mask: net.CIDRMask(128, 128)})
	}
	if len(addrs) == 0 {
		// No network: an empty list is the true answer, not a failure.
		return []netmon.Interface{{
			Interface: &net.Interface{MTU: 1500, Name: androidInterface},
			AltAddrs:  []net.Addr{},
		}}, nil
	}
	return []netmon.Interface{{
		Interface: &net.Interface{MTU: 1500, Name: androidInterface, Flags: net.FlagUp | net.FlagRunning},
		AltAddrs:  addrs,
	}}, nil
}

// outboundIP is the local address the kernel would use to reach addr.
func outboundIP(network, addr string) (netip.Addr, bool) {
	d := net.Dialer{Timeout: 2 * time.Second}
	c, err := d.Dial(network, addr)
	if err != nil {
		return netip.Addr{}, false
	}
	defer c.Close()
	ua, ok := c.LocalAddr().(*net.UDPAddr)
	if !ok {
		return netip.Addr{}, false
	}
	ip, ok := netip.AddrFromSlice(ua.IP)
	if !ok {
		return netip.Addr{}, false
	}
	ip = ip.Unmap()
	if ip.IsLoopback() || ip.IsUnspecified() {
		return netip.Addr{}, false
	}
	return ip, true
}
