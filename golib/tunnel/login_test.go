package tunnel

import (
	"testing"
	"time"

	"tailscale.com/ipn"
	"tailscale.com/ipn/ipnstate"
)

func TestLoginStateFromTheBackendStatus(t *testing.T) {
	past := time.Now().Add(-time.Hour)
	cases := []struct {
		name string
		st   ipnstate.Status
		had  bool
		want string
	}{
		{"running", ipnstate.Status{BackendState: "Running", Self: &ipnstate.PeerStatus{}}, true, LoginLoggedIn},
		{"running with an expired key", ipnstate.Status{BackendState: "Running", Self: &ipnstate.PeerStatus{Expired: true}}, true, LoginExpired},
		{"running with a key expiry in the past", ipnstate.Status{BackendState: "Running", Self: &ipnstate.PeerStatus{KeyExpiry: &past}}, true, LoginExpired},
		{"waiting for the admin to approve", ipnstate.Status{BackendState: "NeedsMachineAuth"}, true, LoginLoggedIn},
		{"needs login after a login: the key ran out", ipnstate.Status{BackendState: "NeedsLogin"}, true, LoginExpired},
		{"needs login, never logged in", ipnstate.Status{BackendState: "NeedsLogin"}, false, LoginNeedsLogin},
		{"still starting", ipnstate.Status{BackendState: "Starting"}, true, LoginUnknown},
	}
	for _, c := range cases {
		if got := loginStateOf(&c.st, c.had); got != c.want {
			t.Errorf("%s: got %q, want %q", c.name, got, c.want)
		}
	}
}

func TestTheLoginNamesAreTheBackendStateNames(t *testing.T) {
	if LoginNeedsLogin != ipn.NeedsLogin.String() || StateRunning != ipn.Running.String() {
		t.Fatal("the exported names drifted from tailscale's")
	}
}

func TestAStoppedNodeHasNoLoginStateToReport(t *testing.T) {
	n := NewNode(t.TempDir(), "gliff-test", "")
	if got := n.LoginState(true); got != LoginUnknown {
		t.Fatalf("got %q, want %q", got, LoginUnknown)
	}
}

func TestCancellingALoginThatIsNotRunningDoesNothing(t *testing.T) {
	n := NewNode(t.TempDir(), "gliff-test", "")
	n.CancelLogin()
}
