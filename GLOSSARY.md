# Gliff Client

A phone and tablet client that shows and drives a remote Hyprland desktop
served by `gliff-server` over ssh.

## Language

**Machine**:
A saved remote computer the user connects to: who to log in as, where it is, and how its screen is shown.
_Avoid_: Host, server, profile, connection

**Tunnel**:
One saved Tailscale login that the app holds itself, with its own control server and device name, through which Machines can be reached without the phone joining the tailnet.
_Avoid_: Tailnet, VPN, profile, proxy

**Direct**:
How a Machine without a Tunnel is reached: straight over whatever network the phone is on.
_Avoid_: Plain, no-tunnel, LAN

**Tailnet**:
Tailscale's private network that a Tunnel logs into; several Tunnels may log into different tailnets.
_Avoid_: Tunnel, VPN
