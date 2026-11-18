# Spec: reach Machines through Tailscale Tunnels

Vocabulary: [GLOSSARY.md](../GLOSSARY.md). Decision record:
[ADR 0001](../docs/adr/0001-tunnels-are-embedded-tailscale-nodes.md).

## Problem Statement

My machines sit on one or more tailnets. To reach them from my phone today,
the phone itself has to join a tailnet through the Tailscale app. That uses
up Android's only VPN slot, puts the phone on just one tailnet at a time, and
sends the phone's other traffic through Tailscale as well. Every time I want
to open a session I have to remember to switch the VPN on, and back off
afterwards.

## Solution

The app holds its own Tailscale logins, called Tunnels, so the phone never
joins a tailnet itself. I create a Tunnel once, log in through the browser or
with an auth key, then choose that Tunnel for each Machine that lives on its
tailnet. Opening one of those Machines connects through the Tunnel. Other
Machines connect Direct, as they do today. The phone's VPN slot stays free,
and Machines on different tailnets can be open at the same time.

## User Stories

### Tunnels

1. As a user, I want to create a Tunnel, so that the app can reach a tailnet without my phone joining it.
2. As a user, I want to log in to a new Tunnel by approving a login URL in my browser, so that I can sign in the way the Tailscale app does.
3. As a user, I want to log in to a new Tunnel by pasting an auth key, so that I can use a pre-approved or tagged key instead of a browser login.
4. As a Headscale user, I want to set a Tunnel's control server URL, so that I can log in to my own control server instead of tailscale.com.
5. As a user, I want the control server to default to tailscale.com, so that I don't have to type it in the common case.
6. As a user, I want a new Tunnel's device name to default to `gliff-<phone model>`, so that I can recognise it in my admin console.
7. As a user, I want to edit the device name before logging in, so that I can follow my own naming scheme.
8. As a user, I want to give each Tunnel a name, so that I can tell my Tunnels apart in the machine editor.
9. As a user, I want to keep several Tunnels, each logged into a different tailnet, so that I can reach Machines on my work and home tailnets alike.
10. As a user, I want a Tailscale screen that lists my Tunnels with their login state, so that I can see which ones are ready to use.
11. As a user, I want to see when a Tunnel is logged out or its key has expired, so that I know to log in again before connecting.
12. As a user, I want to log in to a logged-out Tunnel again from the Tailscale screen, so that I can fix it without recreating it.
13. As a user, I want to log a Tunnel out, so that I can remove the app's device from that tailnet.
14. As a user, I want deleting a Tunnel to list the Machines that use it, so that I know what will change.
15. As a user, I want the Machines of a deleted Tunnel to become Direct after I confirm, so that none of them refers to a Tunnel that no longer exists.
16. As a user, I want a Tunnel's node to stop once login finishes, so that logging in doesn't leave anything running.

### Machines

17. As a user, I want to choose "Direct" or one of my Tunnels in a Machine's editor, so that each Machine connects the way its network needs.
18. As a user, I want a "New tunnel…" entry in that picker, so that I can create a Tunnel without leaving the editor.
19. As a user, I want several Machines to share one Tunnel, so that I only log in once per tailnet.
20. As a user, I want a cloned Machine to keep its Tunnel, so that a clone connects the same way as the original.
21. As a user, I want a Machine's host to accept a MagicDNS short name, a full tailnet name or a `100.x` address when it uses a Tunnel, so that I can address it as I do elsewhere on my tailnet.
22. As a user, I want changing a Machine's Tunnel, or switching between Direct and a Tunnel, to forget its trusted host key, so that I confirm the key again when the same name may reach a different computer.
23. As a user, I want a Machine's tile to show its Tunnel's name, so that I can see at a glance how it will connect.
24. As a user, I want Machines without a Tunnel to behave exactly as they do today, so that adding Tunnels changes nothing for them.
25. As a launcher-shortcut user, I want opening a Machine from the launcher icon's long-press menu to go through its Tunnel, so that shortcuts work the same as the list.

### Connecting

26. As a user, I want opening a Machine that uses a Tunnel to start that Tunnel's node automatically, so that I don't have to switch anything on first.
27. As a user, I want a Tunnel's node to stop after the last session through it closes, so that it doesn't drain my battery in the background.
28. As a user, I want sessions through different Tunnels open at the same time, so that I can work on Machines from two tailnets side by side.
29. As a user, I want a connection through a logged-out Tunnel to fail with a "log in" action, so that I can fix the cause in one tap.
30. As a user, I want a connection that can't reach its Machine through the Tunnel to fail with a message saying so, so that I know the problem is on the tailnet side.
31. As a user, I want a Machine that uses a Tunnel never to fall back to a Direct connection, so that I never connect somewhere I didn't intend on an untrusted network.
32. As a user, I want the connecting screen to show which Tunnel is being used, so that I can tell what the app is waiting for.
33. As a user, I want the session to show whether the Tunnel's path is peer-to-peer or relayed, so that I can tell slow video caused by a relay apart from a gliff bug.
34. As a user, I want the route shown in the session to update when it changes from relayed to peer-to-peer, so that what I see stays true.
35. As a Tailscale SSH user, I want Tailscale SSH to work through a Tunnel, so that I need no `authorized_keys` entry for tailnet Machines.
36. As a user, I want host key trust on first use to work the same through a Tunnel as Direct, so that the security model doesn't change.
37. As a user, I want my phone's VPN slot left untouched, so that my other VPN or firewall apps keep working.
38. As a user, I want my other apps' traffic to stay off the tailnet, so that only gliff's connections go through a Tunnel.
39. As a desktop-mode user, I want windows for Machines on different Tunnels to work independently, so that one Tunnel's failure doesn't affect the other windows.

## Implementation Decisions

- **Domain:** a new `Tunnel` type holds its id, name, control server URL
  (blank means tailscale.com) and device name. Login state is reported by
  the platform rather than stored on the type. A new `TunnelRepository`
  contract, shaped like `MachineRepository`, offers a flow of Tunnels plus
  find, save and remove.
- **Machine:** `Machine` gains an optional Tunnel id (null means Direct).
  `Machine.edited` takes the Tunnel id and resets the host key when the
  Tunnel changes, by the same rule as a change of host or port. Cloning
  copies the Tunnel id.
- **Deleting a Tunnel** is a domain rule, not a screen detail: removing a
  Tunnel turns its Machines Direct and resets their host keys, all in one
  operation. That operation also returns the affected Machines, so the
  confirmation dialog can list them before anything changes.
- **Storage:** Tunnels are stored next to Machines through the existing
  `KeyValueStore`, with a record type in the style of `MachineRecord`.
  Machines saved before this change read back as Direct. Each node's own
  state (keys, login) lives in a per-Tunnel directory in the app's private
  storage, and deleting the Tunnel deletes that directory. Backup is already
  disabled, so node identities can't be restored onto another phone.
- **New platform contract, `TunnelNetwork`** (the only new seam):
  - start the node for a Tunnel, or reuse it if it is already running;
  - log in with an auth key, or expose the login URL and then complete;
  - report login state (logged in, needs login, expired);
  - open a stream connection to a host and port through the node, resolving
    names inside that tailnet;
  - report the current route to a peer (peer-to-peer or relayed) as a flow;
  - log out;
  - stop the node.
- **Android:** `TunnelNetwork` is implemented on the embedded Tailscale Go
  library in userspace networking mode, built with gomobile and shipped in
  every build. Android only, for now. iOS gets no implementation yet, and
  the Tunnel picker is hidden there.
- **Connection path:** the Android `Connector` looks at the Machine's Tunnel.
  For Direct, nothing changes. For a Tunnel, ssh runs over the socket that
  `TunnelNetwork` opens, and ssh stays unaware of Tailscale. This means the
  transport's ssh connect must accept a ready-made socket or socket factory
  in place of `host:port`.
- **Node lifetime:** a component counts the open sessions per Tunnel. It
  starts the node when the first session through a Tunnel begins and stops
  it when the last one ends. Logging in on the Tailscale screen starts the
  node temporarily and stops it once login finishes.
- **Errors:** a connection through a Tunnel fails with a typed error for each
  cause: needs login, peer unreachable, name not found in the tailnet.
  Presentation maps "needs login" to a "log in" action. No error leads to a
  Direct retry.
- **Presentation:**
  - a new Tailscale screen and ViewModel that list Tunnels with login state
    and allow create, edit, login, logout and delete (with the confirmation
    that lists Machines);
  - the machine editor gets a picker: Direct, each Tunnel, then "New
    tunnel…";
  - machine tiles show the Tunnel's name;
  - the connecting state and the session UI show the Tunnel and the route.
- **Defaults:** the device name defaults to `gliff-<device model>`,
  normalised to a valid host name, and stays editable until the first
  login.

## Testing Decisions

- Tests check behaviour the user can see, through ViewModel states and
  repository contents, never the internals of the node or the socket. The
  one new seam is `TunnelNetwork`, replaced by a fake in desktop tests. The
  fake can be logged in or out, can make a peer unreachable, and can change
  the route. It works the way the existing fake `Connector` with `Peer`
  transports does.
- **Domain tests** (prior art: `MachineTest`):
  - `edited` resets the host key when the Tunnel changes, including Direct
    to a Tunnel and back;
  - clones keep their Tunnel;
  - deleting a Tunnel turns its Machines Direct with no host key and leaves
    other Machines alone.
- **Storage tests** (prior art: `StoredRepositoriesTest`): Tunnels survive a
  save and reload; a Machine stored before this change reads back as Direct;
  a Machine's Tunnel id survives a save and reload.
- **ViewModel tests** (prior art: `MachinesViewModelTest`,
  `SessionViewModelTest`, `SessionTabsViewModelTest`):
  - the editor picker lists the Tunnels and saves the chosen one;
  - the Tailscale screen shows login states and its login flow exposes the
    URL;
  - the deletion confirmation lists the right Machines;
  - a session through a logged-out Tunnel fails with the "log in" action;
  - an unreachable peer fails without any Direct attempt;
  - the session shows the route and follows a route change.
- **Node lifetime tests** (prior art: `SessionsTest`): the node starts with
  the first session through its Tunnel; it stays up while a second session
  through that Tunnel is open; it stops when the last one closes; two
  Tunnels run independently.
- **Real tailnet:** one opt-in test, skipped unless credentials are present,
  like `RealServerTest`. It logs a Tunnel in with an auth key and opens a
  gliff session through it. It is never part of the default run.

## Out of Scope

- An iOS implementation of `TunnelNetwork`.
- WireGuard or any other kind of Tunnel.
- Serving the web mirror on a tailnet. It stays on the local network only.
- Switching Tunnels automatically based on Wi-Fi or location.
- Routing the phone's other traffic, exit nodes, subnet routes, or using
  Taildrop.
- Browsing tailnet peers to add Machines.

## Further Notes

- Tailscale SSH authorises by tailnet identity: the Tunnel's user, or its tag
  with a tagged auth key. Its ACLs must allow that identity to reach the
  Machine, and the README should say so.
- The library adds roughly 15–25 MB per CPU architecture. Play's app bundle
  delivers only the architecture each device needs.
- Under Tailscale SSH, `XDG_RUNTIME_DIR` stays absent through a Tunnel just
  as it does today, and the existing workaround still applies.
