# Pinned desktop sources and build steps shared by Linux and macOS.
TOR=15.0.21
XRAY=5ca6f4b7d4dc20a881d4330e498892697627ec0c      # v26.7.28
PSIPHON=97c7eb11de4e7f5ebb3cfe7ee4c823764ca6aa21   # v2.0.44
BYEDPI=7efde1b1296eaaa187b70e951894dde17527489c    # v0.17.3

# source_of <name> <address> <commit> : a clean copy of exactly that commit
source_of() {
  mkdir -p "$W/src/$1"; cd "$W/src/$1"
  [ -d .git ] || { git init -q; git remote add origin "$2"; }
  git cat-file -e "$3^{commit}" 2>/dev/null || git fetch -q --depth 1 origin "$3"
  git checkout -q --force "$3"; git clean -qfdx
}

# replace <file> <old> <new> <count> : stops when the file is not as expected
replace() {
  python3 -I -c 'import sys
f, old, new, count = sys.argv[1:]; text = open(f).read()
assert text.count(old) == int(count), (f, old, text.count(old))
open(f, "w").write(text.replace(old, new))' "$@"
}

go_build() { go build -p "$JOBS" -trimpath -buildvcs=false "$@"; }

psiphon() {
  local tags=PSIPHON_ENABLE_INPROXY,PSIPHON_ENABLE_REFRACTION_NETWORKING
  local info=github.com/Psiphon-Labs/psiphon-tunnel-core/psiphon/common/buildinfo
  source_of psiphon https://github.com/Psiphon-Labs/psiphon-tunnel-core.git "$PSIPHON"
  mkdir -p AmyraxPsiphon; cp "$N"/psiphon/*.go "$N"/underlay/*.go AmyraxPsiphon/
  replace psiphon/TCPConn.go 'if config.DeviceBinder != nil {' 'if config.DeviceBinder != nil && !ipAddrs[index].IsLoopback() {' 1
  go vet -mod=vendor -tags "$tags" ./AmyraxPsiphon
  go test -mod=vendor -tags "$tags" -count=1 ./AmyraxPsiphon
  go_build -mod=vendor -tags "$tags" -ldflags "-s -w -X $info.buildDate=2026-11-26T22:02:01+00:00 \
-X $info.buildRepo=https://github.com/Psiphon-Labs/psiphon-tunnel-core.git -X $info.buildRev=${PSIPHON:0:10} -X $info.goVersion=$GOTOOLCHAIN" \
    -o "$O/amyrax-psiphon" ./AmyraxPsiphon
}
