package tunnel

import (
	"bufio"
	"encoding/binary"
	"io"
	"net"
	"os"
	"strconv"
	"strings"
	"testing"
	"time"

	"golang.org/x/crypto/ssh"
)

// These tests run only against a real tailnet:
//
//	GLIFF_TAILNET_AUTHKEY=tskey-auth-... GLIFF_TAILNET_HOST=machine[:port] \
//	GLIFF_TAILNET_USER=login go test ./tunnel -run RealTailnet -v
//
// The port defaults to 22. GLIFF_TAILNET_USER is the account to open the
// gliff session as (Tailscale SSH authorises the node's identity, so no key is
// sent); without it only the ssh banner is read. GLIFF_TAILNET_CONTROL_URL
// picks another control server. The tests register a device called
// gliff-real-test and log it out again.

// realNode logs a node in with GLIFF_TAILNET_AUTHKEY and returns the machine
// to reach, or skips the test.
func realNode(t *testing.T) (n *Node, host string, port int) {
	t.Helper()
	key := os.Getenv("GLIFF_TAILNET_AUTHKEY")
	target := os.Getenv("GLIFF_TAILNET_HOST")
	if key == "" || target == "" {
		t.Skip("set GLIFF_TAILNET_AUTHKEY and GLIFF_TAILNET_HOST to run against a real tailnet")
	}
	host, port = target, 22
	if h, p, err := net.SplitHostPort(target); err == nil {
		n, err := strconv.Atoi(p)
		if err != nil {
			t.Fatalf("bad port in GLIFF_TAILNET_HOST: %v", err)
		}
		host, port = h, n
	}
	n = NewNode(t.TempDir(), "gliff-real-test", os.Getenv("GLIFF_TAILNET_CONTROL_URL"))
	t.Cleanup(func() { _ = n.Logout(); _ = n.Close() })
	if err := n.LoginWithKey(key); err != nil {
		t.Fatalf("login: %v", err)
	}
	return n, host, port
}

// dialLoopback dials host:port through the node and connects to the loopback
// port that carries the tailnet connection.
func dialLoopback(t *testing.T, n *Node, host string, port int) net.Conn {
	t.Helper()
	local, err := n.Dial(host, port)
	if err != nil {
		t.Fatalf("dial %s:%d: %v", host, port, err)
	}
	c, err := net.DialTimeout("tcp", net.JoinHostPort("127.0.0.1", strconv.Itoa(local)), 5*time.Second)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { c.Close() })
	return c
}

func TestRealTailnetNodeReachesAnSshServer(t *testing.T) {
	n, host, port := realNode(t)
	c := dialLoopback(t, n, host, port)
	_ = c.SetReadDeadline(time.Now().Add(15 * time.Second))
	banner, err := bufio.NewReader(c).ReadString('\n')
	if err != nil {
		t.Fatalf("reading the ssh banner: %v", err)
	}
	if !strings.HasPrefix(banner, "SSH-2.0-") {
		t.Fatalf("not an ssh server, said %q", banner)
	}
}

// A ClientMsg.Hello as proto/Messages.kt encodes it (CBOR): protocol 1, no
// keymap, H.264 only, 1920x1080, one 4:2:0 stream, no features.
var helloBody = []byte{
	0x82, 0x00, 0x83, 0x01, 0x60,
	0x85, 0x81, 0x01, 0x19, 0x07, 0x80, 0x19, 0x04, 0x38, 0x81, 0x02, 0x80,
}

// The Hello and the answer to it travel as frames: u32 body length, u32
// payload length (little-endian), the body (docs/protocol-notes.md).
func TestRealTailnetNodeOpensAGliffSession(t *testing.T) {
	user := os.Getenv("GLIFF_TAILNET_USER")
	if user == "" {
		t.Skip("set GLIFF_TAILNET_USER to open a gliff session through the node")
	}
	n, host, port := realNode(t)
	c := dialLoopback(t, n, host, port)
	conn, chans, reqs, err := ssh.NewClientConn(c, net.JoinHostPort(host, strconv.Itoa(port)), &ssh.ClientConfig{
		User: user,
		// Tailscale SSH authorises by the node's identity: no credential is sent.
		Auth:            []ssh.AuthMethod{},
		HostKeyCallback: ssh.InsecureIgnoreHostKey(),
		Timeout:         20 * time.Second,
	})
	if err != nil {
		t.Fatalf("ssh over the tailnet as %s: %v", user, err)
	}
	client := ssh.NewClient(conn, chans, reqs)
	defer client.Close()
	session, err := client.NewSession()
	if err != nil {
		t.Fatal(err)
	}
	defer session.Close()
	in, err := session.StdinPipe()
	if err != nil {
		t.Fatal(err)
	}
	out, err := session.StdoutPipe()
	if err != nil {
		t.Fatal(err)
	}
	if err := session.Start("gliff-server --stdio --headless"); err != nil {
		t.Fatal(err)
	}

	header := make([]byte, 8)
	binary.LittleEndian.PutUint32(header[0:], uint32(len(helloBody)))
	if _, err := in.Write(append(header, helloBody...)); err != nil {
		t.Fatal(err)
	}
	done := make(chan []byte, 1)
	go func() {
		h := make([]byte, 8)
		if _, err := io.ReadFull(out, h); err != nil {
			done <- nil
			return
		}
		body := make([]byte, binary.LittleEndian.Uint32(h[0:]))
		if _, err := io.ReadFull(out, body); err != nil {
			done <- nil
			return
		}
		done <- body
	}()
	select {
	case body := <-done:
		// ServerMsg.HelloAck is the variant 0 of a two-element CBOR array.
		if len(body) < 2 || body[0] != 0x82 || body[1] != 0x00 {
			t.Fatalf("the first message was not a HelloAck: % x", body)
		}
	case <-time.After(30 * time.Second):
		t.Fatal("gliff-server did not answer the Hello")
	}
}
