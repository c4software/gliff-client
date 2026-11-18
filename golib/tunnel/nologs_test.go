package tunnel

import (
	"os"
	"strings"
	"testing"
	"unsafe"

	"tailscale.com/feature/buildfeatures"
	"tailscale.com/logtail"
)

// tsnet's startLogger always builds a logtail uploader (it ignores
// TS_NO_LOGS_NO_SUPPORT in v1.104.7). The ts_omit_logtail build tag swaps
// the uploader for a no-op type, so no log leaves the device (story 38).
// mise.toml sets the tag for go test; scripts/build-tunnel.sh sets it for the
// AAR.
func TestNoLogUploaderIsBuilt(t *testing.T) {
	if buildfeatures.HasLogTail {
		t.Fatal("built with the Tailscale log uploader: use the ts_omit_logtail tag (mise exec -- go test)")
	}
	if size := unsafe.Sizeof(logtail.Logger{}); size != 0 {
		t.Fatalf("logtail.Logger has %d bytes of state: it is not the no-op", size)
	}
}

func TestTheAarBuildOmitsTheLogUploader(t *testing.T) {
	script, err := os.ReadFile("../../scripts/build-tunnel.sh")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(string(script), "ts_omit_logtail") {
		t.Fatal("scripts/build-tunnel.sh does not build with ts_omit_logtail")
	}
}
