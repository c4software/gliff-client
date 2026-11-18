// Package tunnel is the Tailscale node of one Tunnel, bound to Kotlin with
// gomobile. It runs tsnet in userspace networking mode: no TUN device and no
// VpnService, and only what the app asks the node to dial goes near a tailnet.
//
// Only what gomobile can carry crosses the boundary: strings, ints, []byte,
// errors and exported structs. A Node does not decide its own lifetime: the
// caller starts and stops it (Start, Close), and no other call starts one
// that is stopped, except a login, which is what starts it to begin with.
package tunnel

import (
	"context"
	"errors"
	"fmt"
	"os"
	"strings"
	"sync"
	"time"

	"tailscale.com/client/local"
	"tailscale.com/ipn"
	"tailscale.com/ipn/ipnstate"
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

// statusTimeout bounds one read of the node's status.
const statusTimeout = 5 * time.Second

func init() {
	// tsnet's logger does not read this knob in v1.104.7 (startLogger); the
	// ts_omit_logtail build tag is what stops log upload. This stays for
	// versions that honour it.
	os.Setenv("TS_NO_LOGS_NO_SUPPORT", "true")
}

// Node is the node of one Tunnel. Its methods are safe to call from any
// thread.
type Node struct {
	dir, hostname, controlURL string

	// mu guards srv and the dial context; it is never held while waiting on
	// the network.
	mu  sync.Mutex
	srv *tsnet.Server
	// Ends when the node closes, which aborts the dials under way.
	dialCtx     context.Context
	cancelDials context.CancelFunc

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
// connected to its tailnet. A node that is not running starts with the key; a
// node already running takes it without restarting, so the connections it
// carries stay up. The key is not written anywhere: the node keeps its own
// keys. A login that does not complete leaves the node running; its owner
// stops it.
func (n *Node) LoginWithKey(authKey string) error {
	authKey = strings.TrimSpace(authKey)
	if authKey == "" {
		return &tagged{TagEmptyAuthKey, errors.New("the auth key is empty")}
	}
	srv, err := n.applyKey(authKey)
	if err != nil {
		return err
	}
	ctx, cancel := context.WithTimeout(context.Background(), loginTimeout)
	defer cancel()
	if _, err := srv.Up(ctx); err != nil {
		return &tagged{TagLoginIncomplete, fmt.Errorf("%s: %w", describe(srv), err)}
	}
	return nil
}

// applyKey starts the node with the key, or hands it to the running one.
func (n *Node) applyKey(authKey string) (*tsnet.Server, error) {
	n.mu.Lock()
	defer n.mu.Unlock()
	if n.srv == nil {
		if err := n.startLocked(authKey); err != nil {
			return nil, err
		}
		return n.srv, nil
	}
	lc, err := n.srv.LocalClient()
	if err != nil {
		return nil, err
	}
	ctx, cancel := context.WithTimeout(context.Background(), statusTimeout)
	defer cancel()
	prefs := n.prefs()
	if err := lc.Start(ctx, ipn.Options{AuthKey: authKey, UpdatePrefs: prefs}); err != nil {
		return nil, err
	}
	return n.srv, nil
}

// prefs are what tsnet itself starts its backend with.
func (n *Node) prefs() *ipn.Prefs {
	prefs := ipn.NewPrefs()
	prefs.Hostname = n.hostname
	prefs.WantRunning = true
	if n.controlURL != "" {
		prefs.ControlURL = n.controlURL
	}
	return prefs
}

// State is the node's state: StateStopped, StateRunning, or what the
// Tailscale backend reports otherwise (NeedsLogin, Starting, ...).
func (n *Node) State() string {
	st, err := n.status(false)
	if err != nil {
		return StateStopped
	}
	return st.BackendState
}

// Close stops the node and aborts the dials under way. The login stays in
// its directory. Closing a node that is not running does nothing.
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
	if err := useLogsDirBeside(n.dir); err != nil {
		return err
	}
	srv := &tsnet.Server{
		Dir:        n.dir,
		Hostname:   n.hostname,
		ControlURL: n.controlURL,
		AuthKey:    authKey,
		// What the node would say to the user goes nowhere: the login URL
		// comes through the IPN bus (LoginInBrowser).
		UserLogf: func(string, ...any) {},
	}
	if err := srv.Start(); err != nil {
		_ = srv.Close()
		return err
	}
	n.srv = srv
	n.dialCtx, n.cancelDials = context.WithCancel(context.Background())
	return nil
}

func (n *Node) closeLocked() error {
	if n.cancelDials != nil {
		n.cancelDials()
	}
	if n.srv == nil {
		return nil
	}
	srv := n.srv
	n.srv = nil
	return srv.Close()
}

// client is the running node's local client, nil when it is stopped.
func (n *Node) client() (*tsnet.Server, *local.Client) {
	n.mu.Lock()
	srv := n.srv
	n.mu.Unlock()
	if srv == nil {
		return nil, nil
	}
	lc, err := srv.LocalClient()
	if err != nil {
		return nil, nil
	}
	return srv, lc
}

// status reads the backend status of the running node, with the peers when
// asked; it fails when the node is stopped. It does not hold the node's lock
// while it waits.
func (n *Node) status(peers bool) (*ipnstate.Status, error) {
	_, lc := n.client()
	if lc == nil {
		return nil, errors.New("the node is not running")
	}
	return statusOf(lc, peers, statusTimeout)
}

func statusOf(lc *local.Client, peers bool, timeout time.Duration) (*ipnstate.Status, error) {
	ctx, cancel := context.WithTimeout(context.Background(), timeout)
	defer cancel()
	if peers {
		return lc.Status(ctx)
	}
	return lc.StatusWithoutPeers(ctx)
}

// describe says what a node that failed to come up is waiting for.
func describe(srv *tsnet.Server) string {
	lc, err := srv.LocalClient()
	if err != nil {
		return "no status"
	}
	st, err := statusOf(lc, false, 3*time.Second)
	if err != nil {
		return "no status"
	}
	return strings.Join(append([]string{st.BackendState}, st.Health...), "; ")
}
