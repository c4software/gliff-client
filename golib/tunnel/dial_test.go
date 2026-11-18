package tunnel

import (
	"context"
	"errors"
	"io"
	"net"
	"strconv"
	"testing"
	"time"
)

// echoServer answers every connection by sending back what it reads.
func echoServer(t *testing.T) (host string, port int) {
	t.Helper()
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { ln.Close() })
	go func() {
		for {
			c, err := ln.Accept()
			if err != nil {
				return
			}
			go func() { defer c.Close(); io.Copy(c, c) }()
		}
	}()
	return "127.0.0.1", ln.Addr().(*net.TCPAddr).Port
}

func plainDial(ctx context.Context, network, addr string) (net.Conn, error) {
	var d net.Dialer
	return d.DialContext(ctx, network, addr)
}

func TestTheLoopbackPortCarriesTheTailnetConnection(t *testing.T) {
	host, port := echoServer(t)
	local, err := bridge(context.Background(), plainDial, host, port)
	if err != nil {
		t.Fatal(err)
	}
	c, err := net.Dial("tcp", net.JoinHostPort("127.0.0.1", strconv.Itoa(local)))
	if err != nil {
		t.Fatal(err)
	}
	defer c.Close()
	if _, err := c.Write([]byte("hello")); err != nil {
		t.Fatal(err)
	}
	buf := make([]byte, 5)
	c.SetReadDeadline(time.Now().Add(5 * time.Second))
	if _, err := io.ReadFull(c, buf); err != nil || string(buf) != "hello" {
		t.Fatalf("got %q, %v", buf, err)
	}
}

func TestAFailedDialReturnsTheErrorAndOpensNoPort(t *testing.T) {
	boom := errors.New("peer unreachable")
	port, err := bridge(context.Background(), func(context.Context, string, string) (net.Conn, error) { return nil, boom }, "pi", 22)
	if !errors.Is(err, boom) || port != 0 {
		t.Fatalf("got %d, %v", port, err)
	}
}

func TestOnlyOneConnectionIsAcceptedOnTheLoopbackPort(t *testing.T) {
	host, port := echoServer(t)
	local, err := bridge(context.Background(), plainDial, host, port)
	if err != nil {
		t.Fatal(err)
	}
	addr := net.JoinHostPort("127.0.0.1", strconv.Itoa(local))
	first, err := net.Dial("tcp", addr)
	if err != nil {
		t.Fatal(err)
	}
	defer first.Close()
	// The echo proves the bridge accepted the first and closed its listener.
	first.Write([]byte("x"))
	first.SetReadDeadline(time.Now().Add(5 * time.Second))
	io.ReadFull(first, make([]byte, 1))
	if second, err := net.Dial("tcp", addr); err == nil {
		second.Close()
		t.Fatal("a second connection was accepted")
	}
}

func TestAnUnclaimedPortClosesTheTailnetConnection(t *testing.T) {
	old := acceptTimeout
	acceptTimeout = 100 * time.Millisecond
	defer func() { acceptTimeout = old }()
	closed := make(chan struct{})
	dial := func(context.Context, string, string) (net.Conn, error) {
		a, b := net.Pipe()
		go func() { io.Copy(io.Discard, b); close(closed) }()
		return a, nil
	}
	if _, err := bridge(context.Background(), dial, "pi", 22); err != nil {
		t.Fatal(err)
	}
	select {
	case <-closed:
	case <-time.After(5 * time.Second):
		t.Fatal("the connection stayed open")
	}
}
