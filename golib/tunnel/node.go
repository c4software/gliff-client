// Package tunnel is the Tailscale node of one Tunnel, bound to Kotlin with
// gomobile. It runs tsnet in userspace networking mode: no TUN device and no
// VpnService, and only what the app asks the node to dial goes near a tailnet.
//
// Only what gomobile can carry crosses the boundary: strings, ints, []byte,
// errors and exported structs. Later tickets add to Node without changing what
// is here: a login URL callback and Logout (browser login), a Dial that returns
// the port of a loopback listener bridged to the tailnet connection (ssh over
// the node), and Route (peer-to-peer or relayed).
package tunnel

import (
	"context"
	"errors"
	"fmt"
	"os"
	"strings"
	"sync"
	"time"

	"tailscale.com/tsnet"
)

// The node's state, as Kotlin reads it: the names of ipn.State, or Stopped
// while no node is running.
const (
	StateStopped = "Stopped"
	StateRunning = "Running"
)

// loginTimeout bounds a login. tsnet's Up never gives up by itself: a key the
// control server refuses leaves the node waiting for ever.
const loginTimeout = 60 * time.Second

func init() {
	// Asks for no log upload. tsnet's logger does not read this knob in
	// v1.104.7 (startLogger), so it is a request, not a guarantee: see the
	// follow-up on log upload in the ticket report.
	os.Setenv("TS_NO_LOGS_NO_SUPPORT", "true")
}

// Node is the node of one Tunnel. Its methods are safe to call from any
// thread; they run one at a time.
type Node struct {
	dir, hostname, controlURL string

	mu  sync.Mutex
	srv *tsnet.Server

	// A browser login in progress (login.go); apart from mu so that it can be
	// cancelled while it waits.
	loginMu     sync.Mutex
	cancelLogin context.CancelFunc
}

// NewNode prepares a node and starts nothing. dir holds its keys and login,
// hostname is the device name in the admin console, and controlURL is the
// control server, empty for tailscale.com.
func NewNode(dir, hostname, controlURL string) *Node {
	return &Node{dir: dir, hostname: hostname, controlURL: strings.TrimSpace(controlURL)}
}

// Start runs the node with the login it already holds, if any. It returns
// once the node is up, whether or not it is logged in; State says which.
func (n *Node) Start() error {
	n.mu.Lock()
	defer n.mu.Unlock()
	return n.startLocked("")
}

// LoginWithKey logs the node in with an auth key and returns once it is
// connected to its tailnet. A node already running without that key restarts
// with it. The key is not written anywhere: the node keeps its own keys.
func (n *Node) LoginWithKey(authKey string) error {
	authKey = strings.TrimSpace(authKey)
	if authKey == "" {
		return errors.New("the auth key is empty")
	}
	n.mu.Lock()
	defer n.mu.Unlock()
	if err := n.closeLocked(); err != nil {
		return err
	}
	if err := n.startLocked(authKey); err != nil {
		return err
	}
	ctx, cancel := context.WithTimeout(context.Background(), loginTimeout)
	defer cancel()
	if _, err := n.srv.Up(ctx); err != nil {
		reason := n.describeLocked()
		_ = n.closeLocked()
		return fmt.Errorf("login with the auth key did not complete (%s): %w", reason, err)
	}
	return nil
}

// State is the node's state: StateStopped, StateRunning, or what the
// Tailscale backend reports otherwise (NeedsLogin, Starting, ...).
func (n *Node) State() string {
	n.mu.Lock()
	defer n.mu.Unlock()
	if n.srv == nil {
		return StateStopped
	}
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	lc, err := n.srv.LocalClient()
	if err != nil {
		return StateStopped
	}
	st, err := lc.StatusWithoutPeers(ctx)
	if err != nil {
		return StateStopped
	}
	return st.BackendState
}

// Close stops the node. The login stays in its directory. Closing a node
// that is not running does nothing.
func (n *Node) Close() error {
	n.mu.Lock()
	defer n.mu.Unlock()
	return n.closeLocked()
}

func (n *Node) startLocked(authKey string) error {
	if n.srv != nil {
		return nil
	}
	if n.dir == "" {
		return errors.New("the node has no directory for its keys")
	}
	if err := os.MkdirAll(n.dir, 0o700); err != nil {
		return err
	}
	srv := &tsnet.Server{
		Dir:        n.dir,
		Hostname:   n.hostname,
		ControlURL: n.controlURL,
		AuthKey:    authKey,
		// Anything the node would say about login goes nowhere for now; the
		// browser login ticket reads the URL from here.
		UserLogf: func(string, ...any) {},
	}
	if err := srv.Start(); err != nil {
		_ = srv.Close()
		return err
	}
	n.srv = srv
	return nil
}

func (n *Node) closeLocked() error {
	if n.srv == nil {
		return nil
	}
	srv := n.srv
	n.srv = nil
	return srv.Close()
}

// describeLocked says what a node that failed to come up is waiting for.
func (n *Node) describeLocked() string {
	ctx, cancel := context.WithTimeout(context.Background(), 3*time.Second)
	defer cancel()
	lc, err := n.srv.LocalClient()
	if err != nil {
		return "no status"
	}
	st, err := lc.StatusWithoutPeers(ctx)
	if err != nil {
		return "no status"
	}
	parts := []string{st.BackendState}
	parts = append(parts, st.Health...)
	return strings.Join(parts, "; ")
}
