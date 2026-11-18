package tunnel

import (
	"context"
	"errors"
	"net"
	"strings"
	"testing"
	"time"
)

// The node's lifetime belongs to its owner (TunnelSessions in Kotlin): a Dial
// never starts a node, and closing it aborts the dials under way, so no call
// brings back a node the owner stopped.

func TestDialDoesNotStartAStoppedNode(t *testing.T) {
	n := NewNode(t.TempDir(), "gliff-test", "")
	_, err := n.Dial("pi", 22)
	if err == nil || !strings.HasPrefix(err.Error(), TagNodeStopped) {
		t.Fatalf("got %v, want a %q error", err, TagNodeStopped)
	}
	if got := n.State(); got != StateStopped {
		t.Fatalf("the dial started the node: state %q", got)
	}
}

func TestClosingTheNodeAbortsTheDialsUnderWay(t *testing.T) {
	n := NewNode(t.TempDir(), "gliff-test", "")
	ctx, cancel := context.WithCancel(context.Background())
	n.dialCtx, n.cancelDials = ctx, cancel
	if err := n.Close(); err != nil {
		t.Fatal(err)
	}
	if ctx.Err() == nil {
		t.Fatal("a dial would go on after Close")
	}
}

func TestACancelledContextEndsTheDialWithoutWaitingForThePeer(t *testing.T) {
	ctx, cancel := context.WithCancel(context.Background())
	blocked := func(ctx context.Context, _, _ string) (net.Conn, error) {
		<-ctx.Done()
		return nil, ctx.Err()
	}
	done := make(chan error, 1)
	go func() { _, err := bridge(ctx, blocked, "pi", 22); done <- err }()
	cancel()
	select {
	case err := <-done:
		if !errors.Is(err, context.Canceled) {
			t.Fatalf("got %v", err)
		}
	case <-time.After(5 * time.Second):
		t.Fatal("the dial waited for the peer")
	}
}

func TestAnEmptyKeyIsATaggedError(t *testing.T) {
	err := NewNode(t.TempDir(), "gliff-test", "").LoginWithKey(" ")
	if err == nil || !strings.HasPrefix(err.Error(), TagEmptyAuthKey) {
		t.Fatalf("got %v", err)
	}
}
