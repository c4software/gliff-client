package tunnel

import (
	"strings"
	"testing"
)

func TestANodeWithoutAStateDirectoryRefusesToStart(t *testing.T) {
	n := NewNode("", "gliff-test", "")
	if err := n.Start(); err == nil {
		t.Fatal("started without a directory for its keys")
	}
}

func TestAnEmptyAuthKeyIsRefusedBeforeAnyNetworkUse(t *testing.T) {
	n := NewNode(t.TempDir(), "gliff-test", "")
	err := n.LoginWithKey("  ")
	if err == nil || !strings.Contains(err.Error(), "auth key") {
		t.Fatalf("want an auth key error, got %v", err)
	}
}

func TestAStoppedNodeSaysSoAndCanBeClosedAgain(t *testing.T) {
	n := NewNode(t.TempDir(), "gliff-test", "")
	if got := n.State(); got != StateStopped {
		t.Fatalf("state = %q, want %q", got, StateStopped)
	}
	if err := n.Close(); err != nil {
		t.Fatal(err)
	}
	if err := n.Close(); err != nil {
		t.Fatalf("second close: %v", err)
	}
}
