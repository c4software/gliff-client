package tunnel

import (
	"net/netip"
	"testing"

	"tailscale.com/ipn/ipnstate"
	"tailscale.com/types/key"
)

func peers(ps ...*ipnstate.PeerStatus) *ipnstate.Status {
	st := &ipnstate.Status{Peer: map[key.NodePublic]*ipnstate.PeerStatus{}}
	for _, p := range ps {
		st.Peer[key.NewNode().Public()] = p
	}
	return st
}

func pi() *ipnstate.PeerStatus {
	return &ipnstate.PeerStatus{
		DNSName:      "pi.tail1234.ts.net.",
		TailscaleIPs: []netip.Addr{netip.MustParseAddr("100.64.0.7")},
	}
}

func TestADirectPathIsPeerToPeer(t *testing.T) {
	p := pi()
	p.CurAddr = "192.168.1.20:41641"
	for _, host := range []string{"pi", "pi.tail1234.ts.net", "pi.tail1234.ts.net.", "100.64.0.7"} {
		if got := routeOf(peers(p), host); got != RoutePeerToPeer {
			t.Errorf("%s: route = %q, want %q", host, got, RoutePeerToPeer)
		}
	}
}

func TestAPeerWithoutADirectPathButWithARelayIsRelayed(t *testing.T) {
	derp := pi()
	derp.Relay = "par"
	peer := pi()
	peer.PeerRelay = "1.2.3.4:4000:vni:7"
	for _, p := range []*ipnstate.PeerStatus{derp, peer} {
		if got := routeOf(peers(p), "pi"); got != RouteRelayed {
			t.Errorf("route = %q, want %q", got, RouteRelayed)
		}
	}
}

func TestAnUnknownPeerOrNoPathYetIsUnknown(t *testing.T) {
	if got := routeOf(peers(pi()), "pi"); got != RouteUnknown {
		t.Errorf("idle peer: route = %q, want %q", got, RouteUnknown)
	}
	if got := routeOf(peers(pi()), "nas"); got != RouteUnknown {
		t.Errorf("other peer: route = %q, want %q", got, RouteUnknown)
	}
}

func TestAStoppedNodeHasNoRoute(t *testing.T) {
	if got := NewNode(t.TempDir(), "gliff-test", "").Route("pi"); got != RouteUnknown {
		t.Fatalf("route = %q", got)
	}
}
