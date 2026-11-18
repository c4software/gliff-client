package tunnel

import (
	"context"
	"errors"
	"net"
	"strings"
	"testing"
	"time"
)

func TestAFailedDialIsTaggedWithItsCause(t *testing.T) {
	cases := []struct {
		name string
		err  error
		tag  string
	}{
		{"unknown name", &net.DNSError{Err: "no such host", Name: "pi", IsNotFound: true}, "name-not-found: "},
		{"name that does not resolve", &net.DNSError{Err: "server misbehaving", Name: "pi"}, "name-not-found: "},
		{"timeout", context.DeadlineExceeded, "peer-unreachable: "},
		{"refused", errors.New("connection refused"), "peer-unreachable: "},
	}
	for _, c := range cases {
		_, err := bridge(context.Background(), func(context.Context, string, string) (net.Conn, error) { return nil, c.err }, "pi", 22)
		if err == nil || !strings.HasPrefix(err.Error(), c.tag) {
			t.Errorf("%s: got %v, want prefix %q", c.name, err, c.tag)
		}
		if !errors.Is(err, c.err) {
			t.Errorf("%s: the cause is lost: %v", c.name, err)
		}
	}
}

func TestANodeThatNeedsLoginSaysSoWithoutDialling(t *testing.T) {
	err := requireLogin(context.Background(), func() string { return "NeedsLogin" }, time.Second)
	if err == nil || !strings.HasPrefix(err.Error(), "needs-login: ") {
		t.Fatalf("got %v", err)
	}
}

func TestARunningNodeMayDial(t *testing.T) {
	for _, state := range []string{"Running", "Starting", "Stopped"} {
		if err := requireLogin(context.Background(), func() string { return state }, time.Second); err != nil {
			t.Errorf("%s: %v", state, err)
		}
	}
}

func TestANodeStillStartingIsWaitedForBeforeSayingItNeedsLogin(t *testing.T) {
	states := []string{"NoState", "NoState", "NeedsLogin"}
	i := 0
	state := func() string { s := states[min(i, len(states)-1)]; i++; return s }
	err := requireLogin(context.Background(), state, 5*time.Second)
	if err == nil || !strings.HasPrefix(err.Error(), "needs-login: ") {
		t.Fatalf("got %v", err)
	}
}

func TestANodeThatNeverLeavesNoStateMayStillDial(t *testing.T) {
	if err := requireLogin(context.Background(), func() string { return "NoState" }, 50*time.Millisecond); err != nil {
		t.Fatal(err)
	}
}
