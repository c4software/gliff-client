package tunnel

import (
	"context"
	"strings"
	"time"

	"tailscale.com/ipn/ipnstate"
)

// What Route reports.
const (
	RoutePeerToPeer = "PeerToPeer"
	RouteRelayed    = "Relayed"
	// No path yet (the peer has not been talked to), the peer is not in the
	// tailnet, or the node is stopped.
	RouteUnknown = "Unknown"
)

// routeOf reads the path to the peer named host out of a status: a direct
// address (CurAddr) is peer-to-peer, and a relay (DERP or peer relay) without
// one is relayed. host is a MagicDNS short or full name or a 100.x address.
func routeOf(st *ipnstate.Status, host string) string {
	host = strings.TrimSuffix(strings.ToLower(host), ".")
	for _, p := range st.Peer {
		if !isPeer(p, host) {
			continue
		}
		switch {
		case p.CurAddr != "":
			return RoutePeerToPeer
		case p.Relay != "" || p.PeerRelay != "":
			return RouteRelayed
		}
		return RouteUnknown
	}
	return RouteUnknown
}

func isPeer(p *ipnstate.PeerStatus, host string) bool {
	name := strings.TrimSuffix(strings.ToLower(p.DNSName), ".")
	if name != "" && (name == host || strings.HasPrefix(name, host+".")) {
		return true
	}
	for _, ip := range p.TailscaleIPs {
		if ip.String() == host {
			return true
		}
	}
	return false
}

// Route says how packets reach the peer named host: RoutePeerToPeer,
// RouteRelayed or RouteUnknown. It is a snapshot: a path usually starts
// relayed and turns direct once traffic has flowed, so callers ask again.
func (n *Node) Route(host string) string {
	n.mu.Lock()
	srv := n.srv
	n.mu.Unlock()
	if srv == nil {
		return RouteUnknown
	}
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	lc, err := srv.LocalClient()
	if err != nil {
		return RouteUnknown
	}
	st, err := lc.Status(ctx)
	if err != nil {
		return RouteUnknown
	}
	return routeOf(st, host)
}
