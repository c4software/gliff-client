package tunnel

import (
	"context"
	"errors"
	"net"
	"time"

	"tailscale.com/ipn"
)

// The messages of the errors a node returns for causes Kotlin can name start
// with one of these tags: gomobile hands Kotlin the message and nothing else.
// The text after a tag is for diagnosis, not for the user.
const (
	TagNeedsLogin      = "needs-login: "
	TagNameNotFound    = "name-not-found: "
	TagPeerUnreachable = "peer-unreachable: "
	// Dial on a node that is not running. Only the owner of the node starts it.
	TagNodeStopped = "node-stopped: "
	// LoginWithKey without a key.
	TagEmptyAuthKey = "empty-auth-key: "
	// A login with a key that did not complete: the control server refused the
	// key, or could not be reached in time.
	TagLoginIncomplete = "login-incomplete: "
)

// tagged wraps err so that its message starts with tag and errors.Is still
// finds err.
type tagged struct {
	tag string
	err error
}

func (e *tagged) Error() string { return e.tag + e.err.Error() }
func (e *tagged) Unwrap() error { return e.err }

// classify tags a failure to reach a peer: a name the tailnet could not
// resolve is not the same problem as a peer that does not answer.
func classify(err error) error {
	var dns *net.DNSError
	if errors.As(err, &dns) {
		return &tagged{TagNameNotFound, err}
	}
	return &tagged{TagPeerUnreachable, err}
}

// stateSettleStep is how often requireLogin reads the state while the node
// has not yet found out where its login stands.
const stateSettleStep = 100 * time.Millisecond

// requireLogin fails with a needs-login error when the node is logged out,
// and otherwise waits for it to be Running. A node that just started reports
// NoState until its control server has been asked, then Starting until it
// has the map of the tailnet; a dial before that cannot resolve the
// tailnet's names. It waits up to settle; if the node is still not Running
// by then, the dial goes ahead and fails by itself if it must. It ends
// early, without an error, when ctx ends: the dial that follows reports that.
func requireLogin(ctx context.Context, state func() string, settle time.Duration) error {
	deadline := time.Now().Add(settle)
	for {
		switch s := state(); s {
		case ipn.NeedsLogin.String():
			return &tagged{TagNeedsLogin, errors.New("this device is logged out of the tailnet")}
		case ipn.NoState.String(), ipn.Starting.String(), "":
			if !time.Now().Before(deadline) {
				return nil
			}
			select {
			case <-ctx.Done():
				return nil
			case <-time.After(stateSettleStep):
			}
		default:
			return nil
		}
	}
}
