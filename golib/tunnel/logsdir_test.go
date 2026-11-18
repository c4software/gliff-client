package tunnel

import (
	"os"
	"path/filepath"
	"testing"

	"tailscale.com/logpolicy"
)

// An Android app has no HOME, runs in "/" and may have no usable TMPDIR, so
// Tailscale's own search for a logs directory panics ("no safe place found
// to store log state") when a node starts. The node names one first.
func TestANodeNamesItsLogsDirectoryBeforeTailscaleLooksForOne(t *testing.T) {
	t.Setenv("TS_LOGS_DIR", "")
	t.Setenv("HOME", "")
	t.Setenv("XDG_CACHE_HOME", "")
	nodeDir := filepath.Join(t.TempDir(), "tunnels", "a-tunnel")

	if err := useLogsDirBeside(nodeDir); err != nil {
		t.Fatal(err)
	}

	want := filepath.Join(filepath.Dir(nodeDir), logsDirName)
	if got := logpolicy.LogsDir(t.Logf); got != want {
		t.Fatalf("Tailscale's logs directory is %q, want %q", got, want)
	}
}

func TestALogsDirectoryThatStillExistsIsKept(t *testing.T) {
	kept := t.TempDir()
	t.Setenv("TS_LOGS_DIR", kept)

	if err := useLogsDirBeside(filepath.Join(t.TempDir(), "tunnels", "b")); err != nil {
		t.Fatal(err)
	}

	if got := os.Getenv("TS_LOGS_DIR"); got != kept {
		t.Fatalf("TS_LOGS_DIR is %q, want it kept at %q", got, kept)
	}
}

func TestALogsDirectoryThatWasDeletedIsReplaced(t *testing.T) {
	gone := filepath.Join(t.TempDir(), "gone")
	t.Setenv("TS_LOGS_DIR", gone)
	nodeDir := filepath.Join(t.TempDir(), "tunnels", "c")

	if err := useLogsDirBeside(nodeDir); err != nil {
		t.Fatal(err)
	}

	want := filepath.Join(filepath.Dir(nodeDir), logsDirName)
	if got := os.Getenv("TS_LOGS_DIR"); got != want {
		t.Fatalf("TS_LOGS_DIR is %q, want %q", got, want)
	}
	if fi, err := os.Stat(want); err != nil || !fi.IsDir() {
		t.Fatalf("%q was not created: %v", want, err)
	}
}
