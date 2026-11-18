package tunnel

import (
	"os"
	"path/filepath"
)

// logsDirName is the directory, beside the nodes' own, where Tailscale keeps
// its log configuration and buffers. Nothing is uploaded (ts_omit_logtail).
const logsDirName = ".logs"

// useLogsDirBeside points Tailscale at a logs directory next to nodeDir,
// unless TS_LOGS_DIR already names one that exists.
//
// Without it, a node start panics on Android: Tailscale's logpolicy.LogsDir
// finds no HOME, a working directory of "/" and no temp directory, and
// gives up with "no safe place found to store log state". The setting is
// process-wide, so every node shares the directory; it is replaced if it
// was deleted since.
func useLogsDirBeside(nodeDir string) error {
	if d := os.Getenv("TS_LOGS_DIR"); d != "" {
		if fi, err := os.Stat(d); err == nil && fi.IsDir() {
			return nil
		}
	}
	dir := filepath.Join(filepath.Dir(nodeDir), logsDirName)
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return err
	}
	return os.Setenv("TS_LOGS_DIR", dir)
}
