param([string]$Work = (Join-Path $PSScriptRoot "..\..\build\engines\byedpi"), [string]$OutFile = "")

$ErrorActionPreference = "Stop"
$ProgressPreference = "SilentlyContinue"
[Net.ServicePointManager]::SecurityProtocol = "Tls12"

$commit = "7efde1b1296eaaa187b70e951894dde17527489c"
$zigVersion = "0.15.2"
$zigSha256 = "3a0ed1e8799a2f8ce2a6e6290a9ff22e6906f8227865911fb7ddedc3cc14cb0c"
$dest = if ($OutFile) { $OutFile } else { Join-Path (Resolve-Path (Join-Path $PSScriptRoot "..\..")) "runtime\windows-x64\amyrax-byedpi.exe" }
New-Item -ItemType Directory -Force $Work, (Split-Path $dest) | Out-Null

$zigZip = Join-Path $Work "zig-$zigVersion.zip"
$zig = Join-Path $Work "zig-x86_64-windows-$zigVersion\zig.exe"
if (-not (Test-Path -LiteralPath $zigZip)) {
    # ziglang.org can be very slow; the others are from its own list of mirrors. The checksum below decides.
    foreach ($place in "https://ziglang.org/download/$zigVersion", "https://pkg.hexops.org/zig", "https://zig.linus.dev/zig", "https://zigmirror.com") {
        & curl.exe -sSL --fail --connect-timeout 20 --speed-limit 200000 --speed-time 20 -o "$zigZip.part" "$place/zig-x86_64-windows-$zigVersion.zip"
        if ($LASTEXITCODE -eq 0) { Move-Item -LiteralPath "$zigZip.part" $zigZip -Force; break }
        Write-Host "$place did not give the file"
    }
}
$actual = (Get-FileHash -LiteralPath $zigZip -Algorithm SHA256).Hash
if ($actual -ne $zigSha256) { throw "Checksum of $zigZip is $actual, expected $zigSha256" }
if (-not (Test-Path -LiteralPath $zig)) { Expand-Archive -LiteralPath $zigZip -DestinationPath $Work }

$source = Join-Path $Work "byedpi-0.17.3"
if (-not (Test-Path -LiteralPath (Join-Path $source ".git"))) {
    git clone --quiet -c advice.detachedHead=false --depth 1 --branch v0.17.3 https://github.com/hufrea/byedpi.git $source
    if ($LASTEXITCODE -ne 0) { throw "ByeDPI clone failed" }
}
if ((git -C $source rev-parse HEAD) -ne $commit -or (git -C $source status --porcelain --untracked-files=no)) {
    throw "Expected clean ByeDPI checkout $commit"
}

$copy = Join-Path $Work "patched"
if (Test-Path -LiteralPath $copy) { Remove-Item -LiteralPath $copy -Recurse -Force }
New-Item -ItemType Directory $copy | Out-Null
Copy-Item (Join-Path $source "*.c"), (Join-Path $source "*.h") $copy
Copy-Item -LiteralPath (Join-Path $PSScriptRoot "underlay.c"), (Join-Path $PSScriptRoot "amyrax-byedpi.res") $copy
$anchor = "    if (bind(sfd, (struct sockaddr *)&params.baddr, "
$proxy = [IO.File]::ReadAllText((Join-Path $copy "proxy.c"))
if (($proxy -split [regex]::Escape($anchor)).Count -ne 2) { throw "proxy.c has changed: the place for underlay_bind is not there exactly once" }
$call = "    extern int underlay_bind(int fd, const struct sockaddr *dst);`n    if (underlay_bind(sfd, &dst->sa)) {`n" +
    "        LOG(LOG_E, `"not reachable by the network adapter\n`");`n        close(sfd);`n        return -1;`n    }`n"
[IO.File]::WriteAllText((Join-Path $copy "proxy.c"), $proxy.Replace($anchor, $call + $anchor))

$env:ZIG_GLOBAL_CACHE_DIR = Join-Path $Work "zig-cache"
$env:ZIG_LOCAL_CACHE_DIR = Join-Path $Work "zig-cache"
$files = "packets.c", "main.c", "conev.c", "proxy.c", "desync.c", "mpool.c", "extend.c", "win_service.c", "underlay.c", "amyrax-byedpi.res"
$built = Join-Path $Work "amyrax-byedpi.exe"
Push-Location -LiteralPath $copy
try {
    & $zig cc -target x86_64-windows-gnu -D_DEFAULT_SOURCE -std=c99 -O2 -fno-sanitize=undefined -I. -s -static `
        @files -o $built -lws2_32 -lmswsock
    if ($LASTEXITCODE -ne 0) { throw "ByeDPI build failed" }
} finally {
    Pop-Location
}
Copy-Item -LiteralPath $built -Destination $dest -Force
"amyrax-byedpi.exe sha256 " + (Get-FileHash -LiteralPath $dest -Algorithm SHA256).Hash.ToLower()