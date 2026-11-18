# Each Tunnel is a Tailscale node embedded in the app

To reach a Machine on a tailnet without the phone itself joining it, each Tunnel runs its own userspace Tailscale node inside the app, never the system VPN. The phone's single VPN slot stays free for other apps, and Machines on different tailnets can be open at the same time, as in Haven. The cost: every build carries a Go library of roughly 15–25 MB per CPU architecture, and each running node uses memory and battery. To keep that cost down, a node runs only while a session through its Tunnel is open.

## Considered Options

- **The official Tailscale app**: the phone joins one tailnet at a time and takes the VPN slot. That is exactly what this feature exists to avoid.
- **One node shared by the whole app**: smaller and simpler, but it limits the app to one tailnet.

## Consequences

- A connection through a Tunnel never falls back to Direct. If the Tunnel can't reach the Machine, the connection fails and says why.
- Switching a Machine to another Tunnel, or between Direct and a Tunnel, forgets its trusted host key, because the same name can reach a different computer in another tailnet.
- Android comes first. The Tunnel sits behind a platform contract so that iOS can implement it later.
