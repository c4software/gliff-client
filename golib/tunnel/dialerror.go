package tunnel

import (
	"errors"
	"net"
	"time"
)

// The messages of the errors Dial returns for causes the user can act on start
// with one of these tags: gomobile hands Kotlin the message and nothing else.
const (
	tagNeedsLogin      = "needs-login: "
	tagNameNotFound    = "name-not-found: "
	tagPeerUnreachable = "peer-unreachable: "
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
		return &tagged{tagNameNotFound, err}
	}
	return &tagged{tagPeerUnreachable, err}
}

// stateSettleStep is how often requireLogin reads the state while the node
// has not yet found out where its login stands.
const stateSettleStep = 100 * time.Millisecond

// requireLogin fails with a needs-login error when the node is logged out.
// A node that just started reports NoState until its control server has been
// asked, so it waits up to settle for a better answer; if there is none, the
// dial goes ahead and fails by itself if it must.
func requireLogin(state func() string, settle time.Duration) error {
	deadline := time.Now().Add(settle)
	for {
		switch s := state(); s {
		case "NeedsLogin":
			return &tagged{tagNeedsLogin, errors.New("this device is logged out of the tailnet")}
		case "NoState", "":
			if !time.Now().Before(deadline) {
				return nil
			}
			time.Sleep(stateSettleStep)
		default:
			return nil
		}
	}
}
