package io.github.c4software.gliff.domain.tunnel

/** How packets reach a machine through a Tunnel. */
enum class Route {
    /** Straight to the machine. */
    PeerToPeer,

    /** Through a Tailscale relay: slower, and slow video is then not gliff's fault. */
    Relayed,

    /** No path yet: a session usually starts relayed and turns direct once traffic has flowed. */
    Unknown,
}
