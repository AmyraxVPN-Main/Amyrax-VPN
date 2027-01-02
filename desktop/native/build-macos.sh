#!/usr/bin/env bash
# Build the native programs for the architecture of this Mac.
set -euo pipefail
N="$(cd "$(dirname "$0")" && pwd)"; S="$(cd "$N/../.." && pwd)"
case "$(uname -m)" in
  arm64) arch=arm64; tor_arch=aarch64; sha=83dec16412c1d97b91af603229481dd29f578e1485620ecffd9ac4aabcf6fb46 ;;
  x86_64) arch=x64; tor_arch=x86_64; sha=7e21f5dab4c627e2ff8e894b2039fa49bdd78d12b025f96893d4d6238c6577e4 ;;
  *) echo "Unsupported Mac architecture" >&2; exit 1 ;;
esac
W="$S/desktop/build/engines"; O="$S/desktop/runtime/macos-$arch"; JOBS="${JOBS:-6}"
mkdir -p "$W/src" "$O"
export GO111MODULE=on GOWORK=off CGO_ENABLED=1 MACOSX_DEPLOYMENT_TARGET=13.0
export CGO_CFLAGS="-O2 -mmacosx-version-min=$MACOSX_DEPLOYMENT_TARGET"
export CGO_CXXFLAGS="$CGO_CFLAGS" CGO_LDFLAGS="-mmacosx-version-min=$MACOSX_DEPLOYMENT_TARGET"
export GOTOOLCHAIN="$(go env GOVERSION)"
export CARGO_BUILD_JOBS="$JOBS" CMAKE_POLICY_VERSION_MINIMUM=3.5
export CARGO_PROFILE_RELEASE_LTO=off CARGO_PROFILE_RELEASE_CODEGEN_UNITS=16
source "$N/build-common.sh"

tor() {
  local file="$W/src/tor-mac-$tor_arch-$TOR.tar.gz"
  echo "$sha  $file" | shasum -a 256 -c - >/dev/null 2>&1 ||
    curl -fsSL --retry 3 "https://archive.torproject.org/tor-package-archive/torbrowser/$TOR/tor-expert-bundle-macos-$tor_arch-$TOR.tar.gz" -o "$file"
  echo "$sha  $file" | shasum -a 256 -c -
  mkdir -p "$W/src/tor-mac"; tar xzf "$file" -C "$W/src/tor-mac"
  install -m755 "$W/src/tor-mac/tor/tor" "$O/amyrax-tor"
  install -m755 "$W/src/tor-mac/tor/libevent-2.1.7.dylib" "$O/"
  codesign -fs - "$O/libevent-2.1.7.dylib" "$O/amyrax-tor"
  "$O/amyrax-tor" --version
}

xray() {
  source_of xray https://github.com/XTLS/Xray-core.git "$XRAY"
  go_build -ldflags="-X github.com/xtls/xray-core/core.build=${XRAY:0:7} -s -w -buildid=" -o "$O/amyrax-xray" ./main
}

pt() {
  cd "$S/third_party/webtunnel-client"
  go_build -ldflags="-s -w" -o "$O/amyrax-pt" .
}

byedpi() {
  source_of byedpi https://github.com/hufrea/byedpi.git "$BYEDPI"
  clang -std=c99 -O2 -I. -o "$O/amyrax-byedpi" packets.c main.c conev.c proxy.c desync.c mpool.c extend.c
}

cores() {
  local java="${JAVA_HOME:?set JAVA_HOME to a JDK 17}"
  local target
  target=$(rustc --print host-tuple)
  export RUSTFLAGS="--remap-path-prefix=$S=/amyrax --remap-path-prefix=${CARGO_HOME:-$HOME/.cargo}=/cargo"
  export CFLAGS="-ffile-prefix-map=$S=/amyrax -ffile-prefix-map=${CARGO_HOME:-$HOME/.cargo}=/cargo"
  export CXXFLAGS="$CFLAGS"
  # Direct builds a second, incompatible libaether without the PoW exports.
  for core in aether direct; do
    local lib=aether
    [ "$core" != direct ] || lib=Direct
    export CARGO_TARGET_DIR="$W/target-$core"
    # Keep the Mach-O symbol table aligned for the Apple linker.
    cargo rustc --locked --target "$target" --release --lib --manifest-path "$S/core/$core/Cargo.toml" -- -C strip=none
    install -m755 "$CARGO_TARGET_DIR/$target/release/lib$lib.dylib" "$O/"
    install_name_tool -id "@loader_path/lib$lib.dylib" "$O/lib$lib.dylib"
    strip -S "$O/lib$lib.dylib"
    codesign -fs - "$O/lib$lib.dylib"
  done
  bridge() {
    local file="lib${1}_jni.dylib"
    clang++ -std=c++17 -O2 -dynamiclib -fvisibility=hidden "-I$java/include" "-I$java/include/darwin" \
      -include "$N/jni/linux_compat.h" "-L$O" -Wl,-install_name,"@loader_path/$file" -o "$O/$file" "$2" "-l$3"
  }
  bridge aether "$S/app/src/main/cpp/aether_jni.cpp" aether
  bridge direct "$S/core/direct/android/jni.cpp" Direct
}

proxy() {
  xcrun swiftc -target "$(uname -m)-apple-macosx$MACOSX_DEPLOYMENT_TARGET" -O "$N/macos/proxy.swift" -o "$O/amyrax-proxy"
  "$O/amyrax-proxy" --self-test
}

[ "$#" -gt 0 ] || set -- cores tor xray pt byedpi psiphon proxy
for part in "$@"; do
  case "$part" in
    cores|tor|xray|pt|byedpi|psiphon|proxy) echo "Building $part"; ( "$part" ) ;;
    *) echo "Unknown component: $part" >&2; exit 2 ;;
  esac
done
