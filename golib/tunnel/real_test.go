package tunnel

import (
	"bufio"
	"net"
	"os"
	"strconv"
	"strings"
	"testing"
	"time"
)

// Runs only against a real tailnet:
//
//	GLIFF_TAILNET_AUTHKEY=tskey-auth-... GLIFF_TAILNET_HOST=machine[:port] go test ./tunnel -run RealTailnet -v
//
// The port defaults to 22. The test registers a device called
// gliff-real-test and logs it out again.
func TestRealTailnetNodeReachesAnSshServer(t *testing.T) {
	key := os.Getenv("GLIFF_TAILNET_AUTHKEY")
	target := os.Getenv("GLIFF_TAILNET_HOST")
	if key == "" || target == "" {
		t.Skip("set GLIFF_TAILNET_AUTHKEY and GLIFF_TAILNET_HOST to run against a real tailnet")
	}
	host, port := target, 22
	if h, p, err := net.SplitHostPort(target); err == nil {
		n, err := strconv.Atoi(p)
		if err != nil {
			t.Fatalf("bad port in GLIFF_TAILNET_HOST: %v", err)
		}
		host, port = h, n
	}

	n := NewNode(t.TempDir(), "gliff-real-test", os.Getenv("GLIFF_TAILNET_CONTROL_URL"))
	t.Cleanup(func() { _ = n.Logout(); _ = n.Close() })
	if err := n.LoginWithKey(key); err != nil {
		t.Fatalf("login: %v", err)
	}
	local, err := n.Dial(host, port)
	if err != nil {
		t.Fatalf("dial %s: %v", target, err)
	}
	c, err := net.DialTimeout("tcp", net.JoinHostPort("127.0.0.1", strconv.Itoa(local)), 5*time.Second)
	if err != nil {
		t.Fatal(err)
	}
	defer c.Close()
	_ = c.SetReadDeadline(time.Now().Add(15 * time.Second))
	banner, err := bufio.NewReader(c).ReadString('\n')
	if err != nil {
		t.Fatalf("reading the ssh banner: %v", err)
	}
	if !strings.HasPrefix(banner, "SSH-2.0-") {
		t.Fatalf("not an ssh server, said %q", banner)
	}
}
