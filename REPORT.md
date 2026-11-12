# Android client for gliff: feasibility report

Date: 2026-11-12. Analysed: `omacom/gliff` at `32bb062` (release 0.4.2) and
`c4software/gliff-client` at `a9ef7f7` (android-v1.0.11).

## Verdict

**Feasible, with no server changes.** It is already proven: a third-party
Android client exists, is on Google Play, and talks to an unmodified
`gliff-server`. That changes the first planning question from "can it be done"
to "do we build our own or start from that one" (see [Decision 1](#decision-1-build-new-or-start-from-the-existing-client)).

## What gliff is

A remote desktop for Hyprland. The client runs `ssh -T host gliff-server --stdio`
and speaks a binary protocol over that pipe. No ports, accounts or relay.

- Rust workspace, 12 crates, about 30k lines, MIT. Created 2026-09-12, 309 stars,
  42 forks, very active (about 30 open PRs).
- The server side is Linux and Hyprland only: Wayland capture, VA-API, Vulkan.
  None of that is needed on Android. A client only needs the protocol, an ssh
  client, an H.264 decoder and input mapping.
- The reference client is GTK4 and is not portable to Android. Nothing in
  `crates/gliff` is reusable as code; it is the behavioural reference.

## Why the protocol is easy to implement elsewhere

Source: `crates/gliff-proto` (pure Rust, no I/O, no `unsafe`).

| Aspect | Fact | Where |
|---|---|---|
| Framing | `u32 body_len`, `u32 payload_len` (little-endian), CBOR body, raw payload. Declared never to change. | `frame.rs` |
| Messages | 17 client and 13 server messages, positional CBOR arrays `[variant, [fields]]`. | `msg.rs` |
| Stability | Version 1, `FEATURES` is empty. Peers ignore unknown fields and skip unknown messages. New behaviour is gated by handshake features. | header of `msg.rs` |
| Test vectors | Byte-exact encodings in `encodings_are_stable()`. | `msg.rs` tests |
| Video | H.264 Annex B, High profile, CABAC, one reference, no B-frames, SPS and PPS before every IDR. The CPU-tier server sends Baseline. | `gliff-va/src/h264/writer.rs`, `gliff-sw/src/lib.rs` |
| Chroma | Client lists what it decodes. `Single420` is one ordinary 4:2:0 stream. `Dual420` is two 4:2:0 streams recombined to 4:4:4. | `chroma.rs`, `session.rs:83-100` |
| Colour | BT.709 limited range. | `color.rs` |
| Input | Keys are evdev codes, buttons are evdev `BTN_*`, pointer is in remote logical pixels. | `gliff/src/main.rs:1804`, `hypr-input` |
| Quality | Rate control and the quality ladder are entirely server-side. The client only sends `FrameAck`. | `gliff-server/src/rate.rs` |
| Clipboard | Lazy offer and request, 256 KiB chunks, window of 4, 32 MiB cap per in-memory item, files streamed by index. | `gliff-proto/src/clipboard.rs` |

## Prior art: `c4software/gliff-client`

MIT, Kotlin Multiplatform (Android plus an untested iOS target), 49 commits,
created 2026-10-12, last push 2026-10-27, 9 stars. `minSdk` 29. Uses sshj and
`MediaCodec`. Its `docs/protocol-notes.md` is the most useful single document
for this project.

It has: saved machines, TOFU host keys, an app-generated Ed25519 key, mirror and
headless screens, touch (direct and trackpad), pinch zoom, physical keyboard and
mouse, the remote's keyboard layout, text clipboard, tabs, a web mirror.
`Dual420` appears implemented (commit `11e12e2`, GL recombine) although its
README still lists it as missing. I did not run the app.

What its README lists as not done, which is the gap to a "full" client:

1. Automatic reconnection, and a foreground service so a backgrounded session survives.
2. Images and files in the clipboard.
3. Dead keys.
4. The remote cursor shape (`CursorShape`, `CursorPos`).

Upstream has not merged any third-party client. The README PR listing this one
(#55) and the macOS client PRs (#5, #47) are all still open.

## Android pitfalls already discovered

These come from the existing client's notes, not from my own testing. Each one
cost its author a debugging session, so plan for them from day one.

- **`MediaCodec` shows black on an idle desktop.** The server writes no VUI
  (`writer.rs:166`), so the decoder holds back up to 16 pictures at level 5.1.
  Fix: rewrite the SPS of each keyframe to add a VUI with zero reordering.
- **No `csd`.** `StreamConfig.extradata` is always empty. Configure the codec
  with size only and start on the first IDR.
- **`Dual420` needs raw planes.** The auxiliary stream carries chroma in its
  luma plane, so decoding to a `Surface` is not an option for it. It needs
  `COLOR_FormatYUV420Flexible` output, a plane copy, two codec instances, and a
  GL shader. This is the most expensive part of the video path and the main
  performance risk on weak phones.
- **Keyboard layout.** Hyprland resolves shortcuts with its own configured
  layout whatever the virtual keyboard uploads. The client must read the
  remote's keymap over ssh (`hyprctl getoption input:kb_*`, `xkbcli`) and send
  it in `Hello`.
- **`XDG_RUNTIME_DIR` is missing under Tailscale SSH.** Wrap the remote command
  to default it to `/run/user/$(id -u)`.
- **The first stream arrives before the server reads `Resize`.** Skip decoding
  it or accept one wasted keyframe.
- **Hyprland only accepts scales that are multiples of 1/120** and that divide
  the output into whole logical pixels.
- **Android clipboard is not lazy and cannot be written from the background.**
  Remote copies must be fetched eagerly while the app is in front.

## Risks

| Risk | Severity | Note |
|---|---|---|
| Protocol drift | Medium | Open upstream PRs add audio (#80), screen selection (#128), HEVC (#26), host-ended sessions (#87). The compatibility rules mean an older client keeps working, but "full" is a moving target. |
| `Dual420` performance | Medium | Two hardware decoders plus CPU plane copies per frame. Needs measuring per device. `Single420` is the safe fallback and is negotiated in `Hello`. |
| Background execution | Medium | Android kills idle network sessions. Needs a foreground service and reconnect logic. |
| File clipboard on Android | Medium | No `text/uri-list` clipboard model. Needs a `ContentProvider` for outgoing files and a spool plus share sheet or Downloads for incoming ones. Design work, not a blocker. |
| Touch semantics | Low | The protocol has pointer and wheel only, no touch or gesture messages. Gestures must be synthesised client-side. |
| SSH key storage | Low | Android Keystore only supports Ed25519 from API 33. |
| Upstream relationship | Low | The client will be maintained separately. Do not plan on upstreaming. |

Nothing here is a blocker.

## Decision 1: build new or start from the existing client

This is the one real fork, and it should be settled first.

| | Fork or contribute to `c4software/gliff-client` | New repo from scratch |
|---|---|---|
| Time to a working session | Already works | Rebuild protocol, ssh, decode, input first |
| Path to "full" | Four bounded gaps listed above | Same four gaps, after parity |
| Architecture | Kotlin Multiplatform, Koin, iOS and web mirror code to carry or delete | Android-only, our choices |
| Ownership | Shared with or diverging from its author | Fully ours |
| Risk | Its quality is unreviewed by us | Repeating its solved problems |

**Recommendation: start from the existing client.** Review its code first, then
either contribute the four gaps upstream to it or hard-fork if the review or
the KMP structure is a poor fit. Building from scratch is only justified if
owning an Android-only codebase matters more than speed, and even then its
`proto` module and protocol notes should be the starting material (MIT, keep
the notices).

## Decision 2 (only if building new): Kotlin or a Rust core

| | Pure Kotlin | Rust core over JNI |
|---|---|---|
| Protocol | Reimplement CBOR and messages (about 1,100 lines in the existing client) | Depend on upstream `gliff-proto` directly, so it cannot drift |
| Clipboard engine | Reimplement about 1,750 lines of transfer state machine | Reuse `gliff-transport::clipboard`, including the file spool |
| ssh | sshj | `russh`, since `gliff-transport/src/ssh.rs` spawns the `ssh` binary, which Android lacks |
| Cost | More code to keep in sync by hand | NDK toolchain, JNI boundary, two languages |

I have not verified that `gliff-proto` and `gliff-transport` cross-compile for
Android. Their dependencies (`minicbor`, `tokio`, `rayon`, `bytes`) suggest
they should. A one-hour spike would settle it before committing to this route.

## Scope of a "full" client

Parity with the GTK client, adapted to touch:

- Connection: saved machines, TOFU host keys, key and password auth, jump hosts, reconnect, foreground service.
- Screens: mirror focused or named output, headless output following the window, rotation, multi-window and tabs.
- Video: `Single420` and `Dual420`, low-latency decode, keyframe recovery, view scaling for reduced-resolution rungs, stats overlay.
- Input: touch and trackpad modes, pinch zoom, physical keyboard and mouse, on-screen keyboard with modifier row, remote layout, dead keys, remote cursor shape.
- Clipboard: text, images and files, both directions, with progress and cancel.

## Local environment

This machine has no JDK, Android SDK, `adb`, Gradle or Rust toolchain on
`PATH`. Installing them is the first build step.

## Sources

- `~/Work/tries/gliff` and `~/Work/tries/gliff-client-c4` (local clones used for this report)
- https://github.com/omacom/gliff — `docs/architecture.md`, `crates/gliff-proto`
- https://github.com/c4software/gliff-client — `README.md`, `docs/protocol-notes.md`
- https://github.com/omacom/gliff/pull/55, https://github.com/omacom/gliff/issues/97
