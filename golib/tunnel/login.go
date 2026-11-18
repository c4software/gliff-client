package tunnel

import (
	"context"
	"errors"
	"fmt"
	"time"

	"tailscale.com/ipn"
	"tailscale.com/ipn/ipnstate"
)

// What LoginState reports.
const (
	LoginLoggedIn   = "LoggedIn"
	LoginNeedsLogin = "NeedsLogin"
	LoginExpired    = "Expired"
	// The node has not said yet: it is stopped or still connecting.
	LoginUnknown = "Unknown"
)

// browserLoginTimeout bounds the wait for the user to approve a login URL.
const browserLoginTimeout = 5 * time.Minute

// LoginEvents receives what a browser login has to show the user.
type LoginEvents interface {
	// OnLoginURL is the page the user approves the login on. It may be called
	// again with a fresh URL.
	OnLoginURL(url string)
}

// loginStateOf reads the login out of a backend status. everLoggedIn says
// whether the node has completed a login before: the backend reports a node
// whose key ran out and a node that never logged in alike, as NeedsLogin.
func loginStateOf(st *ipnstate.Status, everLoggedIn bool) string {
	switch st.BackendState {
	case "Running":
		if self := st.Self; self != nil && (self.Expired || (self.KeyExpiry != nil && self.KeyExpiry.Before(time.Now()))) {
			return LoginExpired
		}
		return LoginLoggedIn
	case "NeedsMachineAuth":
		return LoginLoggedIn
	case "NeedsLogin":
		if everLoggedIn {
			return LoginExpired
		}
		return LoginNeedsLogin
	}
	return LoginUnknown
}

// LoginState says where the login of a running node stands: LoginLoggedIn,
// LoginNeedsLogin, LoginExpired, or LoginUnknown while the node is stopped or
// still connecting. everLoggedIn is whether this node completed a login in the
// past, which the node itself cannot tell from one that never did.
func (n *Node) LoginState(everLoggedIn bool) string {
	n.mu.Lock()
	defer n.mu.Unlock()
	if n.srv == nil {
		return LoginUnknown
	}
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	lc, err := n.srv.LocalClient()
	if err != nil {
		return LoginUnknown
	}
	st, err := lc.StatusWithoutPeers(ctx)
	if err != nil {
		return LoginUnknown
	}
	return loginStateOf(st, everLoggedIn)
}

// LoginInBrowser logs the node in the way the Tailscale app does: it hands the
// login URL to events and returns once the user has approved it. It returns an
// error when CancelLogin is called, the node is closed or the wait runs out.
// The node keeps running; the caller stops it.
func (n *Node) LoginInBrowser(events LoginEvents) error {
	ctx, cancel := context.WithTimeout(context.Background(), browserLoginTimeout)
	defer cancel()

	n.mu.Lock()
	if err := n.startLocked(""); err != nil {
		n.mu.Unlock()
		return err
	}
	lc, err := n.srv.LocalClient()
	n.mu.Unlock()
	if err != nil {
		return err
	}

	n.loginMu.Lock()
	n.cancelLogin = cancel
	n.loginMu.Unlock()
	defer func() {
		n.loginMu.Lock()
		n.cancelLogin = nil
		n.loginMu.Unlock()
	}()

	w, err := lc.WatchIPNBus(ctx, ipn.NotifyInitialState)
	if err != nil {
		return err
	}
	defer w.Close()
	asked := false
	for {
		note, err := w.Next()
		if err != nil {
			if ctx.Err() != nil {
				return fmt.Errorf("the login was not completed: %w", ctx.Err())
			}
			return err
		}
		if note.BrowseToURL != nil && events != nil {
			events.OnLoginURL(*note.BrowseToURL)
		}
		if note.State == nil {
			continue
		}
		switch *note.State {
		case ipn.Running, ipn.NeedsMachineAuth:
			return nil
		case ipn.NeedsLogin:
			if !asked {
				asked = true
				if err := lc.StartLoginInteractive(ctx); err != nil {
					return err
				}
			}
		}
	}
}

// CancelLogin abandons a LoginInBrowser under way, which then returns an
// error. It does nothing when no login is waiting.
func (n *Node) CancelLogin() {
	n.loginMu.Lock()
	defer n.loginMu.Unlock()
	if n.cancelLogin != nil {
		n.cancelLogin()
	}
}

// Logout removes this device from its tailnet and discards the node's login.
// It starts the node when it is not running, and leaves it running.
func (n *Node) Logout() error {
	n.mu.Lock()
	defer n.mu.Unlock()
	if err := n.startLocked(""); err != nil {
		return err
	}
	lc, err := n.srv.LocalClient()
	if err != nil {
		return err
	}
	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()
	if err := lc.Logout(ctx); err != nil {
		return errors.Join(errors.New("the logout did not complete"), err)
	}
	return nil
}
