# The desktop version

The same app as on Android: `app/src/main/java` is compiled for the desktop together with what only a computer needs.
Build on the operating system you want to run. The Gradle project selects the host by default.

| Folder | What |
|---|---|
| `src/main`, `src/compat` | window, tray, controller of the tunnel, and the small part of Android the shared code asks for |
| `src/linux`, `src/windows`, `src/macos`, `src/unix` | what differs between the systems |
| `native` | the tunnel helper and our additions to the engines; [how the helper is spoken to](native/tunnel/PROTOCOL.md) |
| `packaging` | installer, icons and licences |

## Install on macOS

On a Mac with Apple Silicon running macOS 13 or later, open **Releases** on this repository's GitHub page.
Choose a release tagged `macos-v<version>` and download `AmyraxVPN-<version>-macos-arm64.zip` under **Assets**.
Unzip it and move `AmyraxVPN.app` to Applications. Java is included. The app is ad hoc signed and has no Apple
notarization, so macOS may block it.

The default mode sets the web and secure web proxies on the primary network service while connected. macOS may request permission.
Only traffic that honors those proxy settings is covered, including when the kill switch is active. The app has no whole-device tunnel,
per-app routing or OpenVPN exits on macOS. Manual proxy mode leaves the system settings alone.
The helper restores the previous settings on disconnect or when the app exits. If the Mac loses power, reopen Amyrax to recover them.
App data lives in `~/Library/Application Support/Amyrax VPN`.

## Build for macOS

Use a native JDK 17 with jlink and jpackage, Xcode Command Line Tools, CMake, Git, Python 3, Go 1.26.10 or later and Rust 1.88 or later.
From the repository root, run

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 17)"
desktop/native/build-macos.sh
./gradlew -p desktop test packageMac
open desktop/build/compose/binaries/main/app/AmyraxVPN.app
```

The build targets macOS 13 or later and the architecture of the build machine. The self-contained app and its Java runtime are also in
`desktop/build/macos/AmyraxVPN-<version>-macos-<arch>.zip`.
For a JDK outside the system Java folders, set `JAVA_HOME` to its `Contents/Home` directory.

The [macOS workflow](../.github/workflows/macos.yml) builds and tests the Apple Silicon ZIP on branch pushes and pull requests
to `main`. To publish the ZIP and `SHA256SUMS.txt` on GitHub Releases, push a tag named `macos-v<version>` matching
`versionName` in `app/build.gradle.kts` (for example, `macos-v1.0.0`).

## Build for Linux

You need a 64-bit PC with git, curl, Python 3, gcc, g++, CMake, clang, Rust, Go 1.21 or newer and JDK 17 (with jlink and
jpackage), and about 5 GB of space. The engines of others are fetched at pinned versions; Tor is the unchanged program of the
Tor Project, checked against its SHA-256.

```sh
export JAVA_HOME=/path/to/jdk-17
desktop/native/build-linux.sh
./gradlew -p desktop packageLinux -PamyraxTarget=linux
# desktop/build/linux/AmyraxVPN-<version>-linux-x64.tar.gz
```

## Build for Windows

On GitHub: Actions > Windows > Run workflow. It builds every engine from its pinned source, runs the tests, makes the installer
(`.msi`) and the zip, installs them once, opens the app and keeps pictures of the screen. Nothing is released by it.

On a PC of your own you need Visual Studio 2022 with C++, LLVM, Rust, Go and JDK 17. Run the `build.ps1` files in `native`,
`native/tor/fetch.ps1` and `core/build-windows.ps1`, then `gradlew -p desktop packageWindows -PamyraxTarget=windows`.

Tests: `./gradlew -p desktop test -PamyraxTarget=linux`, and `cargo test --lib` in `desktop/native/tunnel`.

## How Linux connects

NetworkManager makes a network adapter that belongs to the user, so nothing asks for a password and nothing runs as root. When
the app ends, in whatever way, the adapter goes with its routes and its DNS server. Where NetworkManager is missing or does not allow it, or
while another VPN is on, the app sets the proxy of KDE or GNOME and puts it back afterwards.
