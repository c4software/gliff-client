#!/usr/bin/env bash
# Builds the Tailscale node (golib/tunnel) into an AAR with gomobile, for the
# Android CPU architectures the app ships. Run by Gradle (:shared, the
# buildTunnelLibrary task); runnable by hand for a quicker check:
#
#   mise exec -- scripts/build-tunnel.sh build/tunnel.aar [android/arm64]
#
# Needs Go and the NDK pinned in mise.toml (the NDK is installed with
# sdkmanager, see README "Build: Android"). The versions of gomobile and Tailscale
# are pinned in golib/go.mod and golib/go.sum.
set -euo pipefail

out="${1:?usage: build-tunnel.sh <output.aar> [targets]}"
targets="${2:-android/arm64,android/arm,android/amd64}"
ndk_version="27.3.13750724"

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-$sdk/ndk/$ndk_version}"
[ -d "$ANDROID_NDK_HOME" ] || {
    echo "NDK $ndk_version not found at $ANDROID_NDK_HOME; install it: sdkmanager \"ndk;$ndk_version\"" >&2
    exit 1
}

mkdir -p "$(dirname "$out")"
cd "$root/golib"
# gomobile looks for gobind on the PATH; build the pinned one next to it.
tools="$(mktemp -d)"
trap 'rm -rf "$tools"' EXIT
go build -o "$tools/gobind" golang.org/x/mobile/cmd/gobind
export PATH="$tools:$PATH"
# -trimpath and an empty build id keep the output the same from any checkout;
# -s -w drop symbol tables and DWARF, a third of the size.
# ts_omit_logtail swaps Tailscale's log uploader for a no-op: tsnet ignores
# TS_NO_LOGS_NO_SUPPORT, so the tag is what stops log upload (tunnel/nologs_test.go).
go tool gomobile bind \
    -tags ts_omit_logtail \
    -target="$targets" \
    -androidapi 29 \
    -trimpath \
    -ldflags="-s -w -buildid=" \
    -javapkg io.github.c4software.gliff \
    -o "$out" \
    ./tunnel
