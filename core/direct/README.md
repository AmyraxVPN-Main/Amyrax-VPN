# Direct core

The transport builds as `libDirect.so`; its Android JNI bridge is in `android/jni.cpp`. It keeps its identities and scan
history under `files/direct-wireguard/`.

`src/route.rs` owns the HTTP/2 carrier selection, WireGuard session, range scan, latency ranking, data verification, and
local SOCKS entry point. The build links shared Rust transport primitives from `../aether` into `libDirect.so`.

From the repository root:

```sh
./core/build-android.sh -Abi arm64-v8a -Core Direct
```

```powershell
./core/build-android.ps1 -Abi arm64-v8a -Core Direct
```

Use the same commands with `armeabi-v7a` and `x86_64` for the other Android ABIs. Gradle packages the library with the bridge.

## Licence

Copyright (c) 2026 Amyrax VPN. The core is licensed under [AGPL-3.0-only](LICENSE). Code by others, including the Aether
transport primitives, keeps its authors, licences and notices: see the [third-party notices](../../THIRD_PARTY_NOTICES.md).
