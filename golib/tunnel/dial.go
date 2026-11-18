package tunnel

import (
	"context"
	"errors"
	"io"
	"net"
	"strconv"
	"sync"
	"time"

	"tailscale.com/ipn"
)

// dialTimeout bounds reaching a peer, name lookup included.
const dialTimeout = 20 * time.Second

// loginSettle is how long Dial waits for a node that just started to be
// logged in and have the map of its tailnet.
const loginSettle = 10 * time.Second

// acceptTimeout is how long the loopback port waits for Kotlin to connect.
//
// Any app on the device can reach 127.0.0.1, so another app could connect to
// the port before ssh does. Android gives no way to tell who connected (the
// sockets table in /proc is closed to apps since Android 10), so the port is
// kept as a short window: one connection, 10 seconds, bound to loopback only.
// What an intruder would get is the ssh server's banner and a failed key
// exchange: ssh checks the server's host key, which the intruder cannot forge
// (the connecting session then fails with a changed-key error).
var acceptTimeout = 10 * time.Second

// Dial connects the node to host:port inside its tailnet, resolving host with
// the tailnet's names (MagicDNS short and full names, or a 100.x address), and
// returns a port on 127.0.0.1. The first connection made to that port is the
// tailnet connection; no one else gets it.
//
// The node must be running: a Dial never starts one, so a node its owner has
// stopped does not come back. Closing the node aborts a Dial under way.
//
// Dialling first keeps failures at this call, where Kotlin can read them,
// instead of showing up as a socket that closes.
func (n *Node) Dial(host string, port int) (int, error) {
	n.mu.Lock()
	srv, ctx := n.srv, n.dialCtx
	n.mu.Unlock()
	if srv == nil {
		return 0, &tagged{TagNodeStopped, errors.New("the node is not running")}
	}
	// A logged-out node would only hang until the dial timeout.
	if err := requireLogin(ctx, n.State, loginSettle); err != nil {
		return 0, err
	}
	local, err := bridge(ctx, srv.Dial, host, port)
	if err != nil && n.State() == ipn.NeedsLogin.String() {
		// The login ended while dialling, e.g. the key expired.
		return 0, &tagged{TagNeedsLogin, err}
	}
	return local, err
}

type dialFunc func(ctx context.Context, network, addr string) (net.Conn, error)

// bridge dials host:port with dial, giving up when ctx ends or after
// dialTimeout, and offers the connection on a loopback port, for one
// connection and for acceptTimeout.
func bridge(parent context.Context, dial dialFunc, host string, port int) (int, error) {
	ctx, cancel := context.WithTimeout(parent, dialTimeout)
	defer cancel()
	remote, err := dial(ctx, "tcp", net.JoinHostPort(host, strconv.Itoa(port)))
	if err != nil {
		return 0, classify(err)
	}
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		remote.Close()
		return 0, err
	}
	timeout := acceptTimeout
	go func() {
		ln.(*net.TCPListener).SetDeadline(time.Now().Add(timeout))
		local, err := ln.Accept()
		ln.Close()
		if err != nil {
			remote.Close()
			return
		}
		pipe(local, remote)
	}()
	return ln.Addr().(*net.TCPAddr).Port, nil
}

// pipe copies both ways until either side ends, then closes both.
func pipe(a, b net.Conn) {
	var once sync.Once
	closeBoth := func() { a.Close(); b.Close() }
	go func() { io.Copy(a, b); once.Do(closeBoth) }()
	io.Copy(b, a)
	once.Do(closeBoth)
}
