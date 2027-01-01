# The desktop version

The same app as on Android: `app/src/main/java` is compiled for the desktop together with what only a computer needs.
The Linux version is made on a PC (below); the Windows version on a clean Windows machine of GitHub, see "Build for Windows".

| Folder | What |
|---|---|
| `src/main`, `src/compat` | window, tray, controller of the tunnel, and the small part of Android the shared code asks for |
| `src/linux`, `src/windows` | what differs between the systems |
| `native` | the tunnel helper and our additions to the engines; [how the helper is spoken to](native/tunnel/PROTOCOL.md) |
| `packaging` | installer, icons and licences |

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

## How it connects

NetworkManager makes a network adapter that belongs to the user, so nothing asks for a password and nothing runs as root. When
the app ends, in whatever way, the adapter goes with its routes and its DNS server. Where NetworkManager is missing or does not allow it, or
while another VPN is on, the app sets the proxy of KDE or GNOME and puts it back afterwards.
