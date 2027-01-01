#!/usr/bin/env python3
"""Gathers what one release needs into release/<version>/ and publishes nothing.

    ./gradlew :app:assembleRelease
    python3 scripts/release.py [folder with the APKs] [the Linux package] [folder with the Windows files]

It refuses APKs that are unsigned, signed with a test key, signed with another key than the last release, or that do not
carry the version of app/build.gradle.kts. update.json is what installed apps read to learn about the new version.
"""
import hashlib, json, os, re, shutil, subprocess, sys, tarfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
KINDS = ("arm64-v8a", "armeabi-v7a", "universal", "x86_64", "x86")


def stop(why):
    sys.exit(f"release: {why}")


def tool(name):
    local = ROOT / "local.properties"
    homes = [os.environ.get("ANDROID_HOME"), os.environ.get("ANDROID_SDK_ROOT")]
    if local.is_file():
        homes += re.findall(r"(?m)^sdk\.dir=(.+)$", local.read_text())
    for home in filter(None, homes):
        found = sorted(Path(home).glob(f"build-tools/*/{name}"))
        if found:
            return str(found[-1])
    return shutil.which(name) or stop(f"{name} was not found; set ANDROID_HOME")


def run(*words):
    done = subprocess.run(words, capture_output=True, text=True)
    return done.stdout if done.returncode == 0 else stop(f"{Path(words[0]).name} failed on {words[-1]}:\n{done.stderr or done.stdout}")


gradle = (ROOT / "app/build.gradle.kts").read_text(encoding="utf-8")
brand = (ROOT / "app/src/main/java/com/amyrax/app/core/Brand.kt").read_text(encoding="utf-8")
version = re.search(r'versionName = "([^"]+)"', gradle)[1]
code = re.search(r"versionCode = (\d+)", gradle)[1]
package = re.search(r'applicationId = "([^"]+)"', gradle)[1]
name = re.search(r'NAME = "([^"]+)"', brand)[1]
prefix = re.search(r'FILE_PREFIX = "([^"]+)"', brand)[1]
page = "https://github.com/" + re.search(r'REPOSITORY = "([^"]+)"', brand)[1]

source = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "app/build/outputs/apk/release"
notes = ROOT / f".github/releases/{version}.md"
notes.is_file() or stop(f"write the release text first: {notes.relative_to(ROOT)}")

files, signers = [], set()
for kind in KINDS:
    apk = source / f"{prefix}-{version}-{kind}.apk"
    apk.is_file() or stop(f"missing {apk}")
    about = run(tool("aapt2"), "dump", "badging", str(apk)).splitlines()[0]
    for word in (f"name='{package}'", f"versionCode='{code}'", f"versionName='{version}'"):
        word in about or stop(f"{apk.name} is not {word}")
    proof = run(tool("apksigner"), "verify", "--print-certs", str(apk))
    if re.search(r"CN=(Android Debug|Local test)", proof):
        stop(f"{apk.name} is signed with a test key; phones could never update from it")
    signers |= set(re.findall(r"Signer #1 certificate SHA-256 digest: (\w+)", proof))
    files.append(apk)
linux = Path(sys.argv[2]) if len(sys.argv) > 2 else ROOT / f"desktop/build/linux/{prefix}-{version}-linux-x64.tar.gz"
linux.is_file() or stop(f"missing {linux}; build it as desktop/README.md says")
linux.name == f"{prefix}-{version}-linux-x64.tar.gz" or stop(f"{linux.name} is not the Linux package of {version}")
with tarfile.open(linux) as package_file:
    inside = package_file.extractfile(f"{prefix}/version").read().decode().strip()
inside == version or stop(f"{linux.name} holds version {inside}")
files.append(linux)
if len(sys.argv) > 3:
    for ending in ("msi", "zip"):
        made = Path(sys.argv[3]) / f"{prefix}-{version}-windows-x64.{ending}"
        made.is_file() or stop(f"missing {made}")
        files.append(made)
len(signers) == 1 or stop(f"expected one signer, found {len(signers)}")

signer, known = signers.pop(), ROOT / ".github/releases/signer.txt"
if known.is_file() and known.read_text().strip() != signer:
    stop("signed with another key than the last release; installed apps would refuse the update")

out = ROOT / "release" / version
out.mkdir(parents=True, exist_ok=True)
assets, sums = [], []
for apk in files:
    digest = hashlib.sha256(apk.read_bytes()).hexdigest()
    shutil.copyfile(apk, out / apk.name)
    sums.append(f"{digest}  {apk.name}")
    assets.append({"name": apk.name, "size": apk.stat().st_size, "digest": f"sha256:{digest}",
                   "browser_download_url": f"{page}/releases/download/{version}/{apk.name}"})
body = notes.read_text(encoding="utf-8")
(out / "update.json").write_text(json.dumps({"tag_name": version, "name": f"{name} {version}",
    "html_url": f"{page}/releases/tag/{version}", "body": body, "assets": assets}, ensure_ascii=False, indent=1), encoding="utf-8")
(out / "SHA256SUMS.txt").write_text("\n".join(sums) + "\n")
known.write_text(signer + "\n")

print(f"{out} is ready; nothing has been published.\nSigner SHA-256: {signer}\n\nTo publish it:\n"
      f"gh release create {version} {out}/* --repo {page.removeprefix('https://github.com/')} --title '{name} {version}' --notes-file {notes}")
