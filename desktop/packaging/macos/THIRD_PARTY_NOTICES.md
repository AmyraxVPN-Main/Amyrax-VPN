# Notices for the macOS version

Amyrax VPN is free software under the GNU Affero General Public License, version 3 (`licenses/AGPL-3.0.txt`).
Source: https://github.com/AmyraxVPN-Main/Amyrax-VPN.

It contains the work of others. The texts of their licences are in this folder, those of the
Java runtime in `Contents/runtime/Contents/Home/legal`. The programs named `amyrax-*` run as separate processes. Paths such as
`desktop/native/...` are in the source repository.

## Engines, in `Contents/app/resources`

| File | Project and version | Licence | Text in `licenses` |
|---|---|---|---|
| `libaether.dylib`, `libaether_jni.dylib` | WARP core, `core/aether`; not affiliated with Aether, see the trademark notice | AGPL-3.0 | `AGPL-3.0.txt`, `AETHER-TRADEMARK.md` |
| `libDirect.dylib`, `libdirect_jni.dylib` | Direct core, `core/direct` | AGPL-3.0 | `AGPL-3.0.txt` |
| inside both | Cloudflare quiche (`core/quiche`) | BSD-2-Clause | `quiche.txt` |
| inside both | BoringSSL, from the crate boring-sys 4.22.0, and the other Rust libraries | see the file | `Rust-libraries.txt`, `boringtun.txt` |
| `amyrax-psiphon` | Psiphon tunnel-core v2.0.44, commit `97c7eb11de4e7f5ebb3cfe7ee4c823764ca6aa21`, **modified** | GPL-3.0 | `Psiphon-GPL-3.0.txt` |
| `amyrax-xray` | Xray-core v26.7.28, commit `5ca6f4b7d4dc20a881d4330e498892697627ec0c`, built from source | MPL-2.0 | `Xray-MPL-2.0.txt` |
| `amyrax-tor`, `libevent-2.1.7.dylib` | Tor with OpenSSL and libevent, unchanged, from the Tor expert bundle 15.0.21 | BSD-3-Clause and others | `Tor-*.txt` |
| `amyrax-pt` | own small program (`third_party/webtunnel-client`) with WebTunnel v0.0.7, lyrebird (obfs4) `0b5d00a0abb2` and Snowflake v2.15.5 of the Tor Project | see the file | `Go-libraries.txt` |
| `amyrax-byedpi` | ByeDPI v0.17.3, commit `7efde1b1296eaaa187b70e951894dde17527489c` | MIT | `ByeDPI.txt` |

The Go libraries inside `amyrax-xray`, `amyrax-pt` and `amyrax-psiphon` are listed with their versions and licences in
`Go-libraries.txt`.

### Source code of the changed programs

The macOS build uses [Psiphon](https://github.com/Psiphon-Labs/psiphon-tunnel-core) at the commit above.
The `changed-engines` folder contains the source additions and the build scripts that apply the patch.

## The program itself

| Part | Version | Licence | Text |
|---|---|---|---|
| Java runtime, Eclipse Temurin (OpenJDK), reduced with jlink | 17.0.21.1+2 | GPL-2.0 with Classpath Exception | `Contents/runtime/Contents/Home/legal` |
| Kotlin and kotlinx libraries | 2.0.21, coroutines 1.9.0 | Apache-2.0 | `Apache-2.0.txt` |
| Compose Multiplatform and AndroidX (JetBrains, Google) | 1.7.3 | Apache-2.0 | `Apache-2.0.txt` |
| Skiko (JetBrains) with Skia, ICU, HarfBuzz and other libraries | 0.8.18 | Apache-2.0; BSD-3-Clause and others | `Apache-2.0.txt`, `Skia.txt`; ICU, HarfBuzz, FreeType, libpng and zlib: `Contents/runtime/Contents/Home/legal` |
| Java Native Access (JNA) | 5.15.0 | Apache-2.0 (chosen) or LGPL-2.1 | `JNA.txt`, `Apache-2.0.txt` |
| Bouncy Castle | 1.78.1 | MIT-style | `BouncyCastle.txt` |
| ZXing core | 3.5.3 | Apache-2.0 | `Apache-2.0.txt` |
| Vazirmatn UI FD, Estedad FD, Plus Jakarta Sans, Roboto | | SIL OFL 1.1 | `Vazirmatn-OFL.txt`, `Estedad-OFL.txt`, `Plus-Jakarta-Sans-OFL.txt`, `Roboto-OFL.txt` |
| flag-icons / FlagCDN | | MIT | `flag-icons.txt` |

Source of the Java runtime: https://github.com/adoptium/jdk17u, tag `jdk-17.0.21.1+2`.

The presets of the Direct route are adapted from https://github.com/patterniha/Serverless-for-Iran and
https://github.com/patterniha/MITM-DomainFronting, both GPL-3.0 (same text as `Psiphon-GPL-3.0.txt`). Their authorship is
retained; AGPL-3.0 section 13 permits the combination.
