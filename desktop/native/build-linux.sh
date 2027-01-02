#!/usr/bin/env bash
# Builds everything the Linux version starts or loads, into desktop/runtime/linux-x64.
#
#   desktop/native/build-linux.sh [tor xray psiphon pt byedpi cores tunnel]      without names: all of them
#
# Needs: git, curl, python3, gcc, g++, cmake, clang, Rust, Go 1.21 or newer (it gets the exact version below by itself) and a
# JDK 17 in JAVA_HOME. Sources of others are fetched at the pinned versions into desktop/build/engines. Changes nothing else.
#   AMYRAX_WORK, AMYRAX_OUT   other folders for the work and for the result
#   JOBS                      how many things to compile at the same time (4)
set -euo pipefail
N="$(cd "$(dirname "$(readlink -f "$0")")" && pwd)"; S="$(cd "$N/../.." && pwd)"
W="${AMYRAX_WORK:-$S/desktop/build/engines}"; O="${AMYRAX_OUT:-$S/desktop/runtime/linux-x64}"; JOBS="${JOBS:-4}"
mkdir -p "$W/src" "$W/log" "$O"; W="$(cd "$W" && pwd)"; O="$(cd "$O" && pwd)"

export GOTOOLCHAIN=go1.26.10 GOWORK=off GOOS=linux GOARCH=amd64 GOAMD64=v1 CGO_ENABLED=0 GOFLAGS=
export CARGO_TARGET_DIR="${CARGO_TARGET_DIR:-$W/target}" CARGO_BUILD_JOBS="$JOBS"
# The programs do not tell where they were built.
export RUSTFLAGS="--remap-path-prefix=$S=/amyrax --remap-path-prefix=${CARGO_HOME:-$HOME/.cargo}=/cargo --remap-path-prefix=$W=/work"
export CFLAGS="-ffile-prefix-map=$S=/amyrax -ffile-prefix-map=${CARGO_HOME:-$HOME/.cargo}=/cargo -ffile-prefix-map=$CARGO_TARGET_DIR=/target" CXXFLAGS=
CXXFLAGS="$CFLAGS"

source "$N/build-common.sh"
TOR_SHA256=40ef58c536d7077543a25707be5ba467f4b6bcdbafdc015daa25bcf9cb1edc11

tor() {
  local name="tor-expert-bundle-linux-x86_64-$TOR.tar.gz" file="$W/src/tor.tar.gz"
  echo "$TOR_SHA256  $file" | sha256sum -c --status 2>/dev/null ||
    curl -q -sS --fail -L --retry 3 -o "$file" "https://archive.torproject.org/tor-package-archive/torbrowser/$TOR/$name"
  echo "$TOR_SHA256  $file" | sha256sum -c
  rm -rf "$W/src/tor"; mkdir -p "$W/src/tor"; tar -xzf "$file" -C "$W/src/tor"
  install -m755 "$W/src/tor/tor/tor" "$O/amyrax-tor"
  install -m755 -t "$O" "$W"/src/tor/tor/{libcrypto.so.3,libssl.so.3,libevent-2.1.so.7}
  # Tor and the OpenVPN of the system stay as they are; this ties their connections to the real adapter from outside.
  gcc -std=gnu11 -O2 -fPIC -shared -s -Wall -include "$N/underlay/older_glibc.h" -o "$O/libamyrax-bind.so" "$N/underlay/preload.c" -ldl -lpthread
  gcc -std=gnu11 -O2 -s -Wall -include "$N/underlay/older_glibc.h" -o "$O/amyrax-gate" "$N/openvpn/gate.c"
}

xray() {
  source_of xray https://github.com/XTLS/Xray-core.git "$XRAY"
  python3 -I -c 'import json, sys
out, main, ours = sys.argv[1:]
files = {n: "underlay" for n in ("underlay.go", "underlay_linux.go", "underlay_windows.go", "app_linux.go")}
files |= {n: "xray" for n in ("underlay_xray.go", "underlay_xray_linux.go")}
json.dump({"Replace": {f"{main}/{n}": f"{ours}/{folder}/{n}" for n, folder in files.items()}}, open(out, "w"))' \
    "$W/xray-overlay.json" "$PWD/main" "$N"
  go_build -overlay "$W/xray-overlay.json" -gcflags=all=-l=4 \
    -ldflags="-X github.com/xtls/xray-core/core.build=${XRAY:0:7} -s -w -buildid=" -o "$O/amyrax-xray" ./main
}

pt() {
  rm -rf "$W/src/pt"; mkdir -p "$W/src/pt"; cp "$S"/third_party/webtunnel-client/* "$N"/underlay/*.go "$W/src/pt/"; cd "$W/src/pt"
  replace transport.go 'net.DialTimeout(' 'underlayDialTimeout(' 2
  # Snowflake opens connections of its own that cannot be tied to an adapter.
  replace main.go 'if method != methodWebTunnel {' \
    $'if method == methodSnowflake && bound != nil {\n\t\treturn nil, false, errNoAdapter\n\t}\n\tif method != methodWebTunnel {' 1
  go_build -ldflags "-s -w" -buildmode=pie -o "$O/amyrax-pt" .
}

byedpi() {
  source_of byedpi https://github.com/hufrea/byedpi.git "$BYEDPI"
  cp "$N/byedpi/underlay_linux.c" "$N/underlay/underlay_linux.h" "$N/underlay/app_linux.h" .
  replace proxy.c '    if (bind(sfd, (struct sockaddr *)&params.baddr, ' $'    extern int underlay_bind(int fd, const struct sockaddr *dst);\n    if (underlay_bind(sfd, &dst->sa)) {\n        LOG(LOG_E, "not reachable by the network adapter\\n");\n        close(sfd);\n        return -1;\n    }\n    if (bind(sfd, (struct sockaddr *)&params.baddr, ' 1
  gcc -D_DEFAULT_SOURCE -std=c99 -O2 -I. -s -include "$N/underlay/older_glibc.h" -o "$O/amyrax-byedpi" \
    packets.c main.c conev.c proxy.c desync.c mpool.c extend.c underlay_linux.c -lpthread
}

cores() {
  local java="${JAVA_HOME:?set JAVA_HOME to a JDK 17}"
  cargo build --locked --release --lib --manifest-path "$S/core/aether/Cargo.toml"
  cargo build --locked --release --manifest-path "$S/core/direct/Cargo.toml"
  install -m755 -t "$O" "$CARGO_TARGET_DIR/release/libaether.so" "$CARGO_TARGET_DIR/release/libDirect.so"
  bridge() {
    g++ -std=c++17 -O2 -fPIC -shared -fvisibility=hidden -Wall -s "-I$java/include" "-I$java/include/linux" \
      -include "$N/jni/linux_compat.h" "$@" -Wl,-rpath,'$ORIGIN' "-L$O"
  }
  bridge -o "$O/libaether_jni.so" "$S/app/src/main/cpp/aether_jni.cpp" "$N/jni/aether_binding_jni.cpp" -laether
  bridge -o "$O/libdirect_jni.so" "$S/core/direct/android/jni.cpp" "$N/jni/direct_gate_jni.cpp" "$N/jni/direct_binding_jni.cpp" -lDirect
}

tunnel() {
  cargo build --locked --release --bin amyrax-tunnel --manifest-path "$N/tunnel/Cargo.toml"
  install -m755 "$CARGO_TARGET_DIR/release/amyrax-tunnel" "$O/amyrax-tunnel"
}

all=(tor xray psiphon pt byedpi cores tunnel)
[ $# -gt 0 ] || set -- "${all[@]}"
failed=0
for part in "$@"; do
  [[ " ${all[*]} " == *" $part "* ]] || { echo "There is no part \"$part\". Parts: ${all[*]}"; exit 2; }
  # A program of its own, since "set -e" does not work inside a condition.
  set +e; ( set -e; "$part" ) > "$W/log/$part.log" 2>&1; code=$?; set -e
  if [ $code = 0 ]; then echo "$part: ok"; else failed=1; echo "$part: FAILED, see $W/log/$part.log"; tail -n 15 "$W/log/$part.log"; fi
done
exit $failed
