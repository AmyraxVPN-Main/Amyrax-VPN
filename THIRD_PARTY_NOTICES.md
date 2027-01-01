# Third-party notices

These are the notices of the Android version. The desktop packages carry their own:
[Linux](desktop/packaging/linux/THIRD_PARTY_NOTICES.md), [Windows](desktop/THIRD_PARTY_NOTICES.md).

## Xray-core

- Version: `v26.7.28`
- Commit: `5ca6f4b7d4dc20a881d4330e498892697627ec0c`
- Purpose: SOCKS inbound and Trojan/WebSocket/TLS/finalmask outbound
- License: MPL-2.0
- Bundled license: `third_party/xray-LICENSE.txt`
- Upstream: https://github.com/XTLS/Xray-core

Bundled Android executable hashes:

```text
arm64-v8a   BA33E8A5518353DB9F5DEC80B3A4133063C3F5F71EB8E64D99DED4FA9DC0F458
armeabi-v7a FB910409903B4AF3A3A673489C27C99398C7D7A3C02C496ECD87698FF50EA735
x86_64      494154A10429A43494D14AC1A78F44870206121D6E8AFBEE6ED94CF3CF68999A
```

## flag-icons / FlagCDN

- Purpose: bundled ISO country flag PNGs shown by SNI Config Maker
- License: MIT
- Bundled license: `third_party/flag-icons-LICENSE.txt`
- Upstream: https://github.com/lipis/flag-icons
- Distribution endpoint: https://flagcdn.com/
- Changes: flags of plain shapes are drawn anew at a higher resolution; the flag of Iran shows its three colours only

## Vazirmatn UI FD

- Purpose: Persian Home interface typography with Farsi digits
- License: SIL Open Font License 1.1
- Bundled license: `third_party/vazirmatn-OFL.txt`
- Upstream: https://github.com/rastikerdar/vazirmatn

## Estedad FD

- Purpose: Persian headings
- License: SIL Open Font License 1.1
- Bundled license: `third_party/estedad-OFL.txt`
- Upstream: https://github.com/aminabedi68/Estedad

## Plus Jakarta Sans

- Purpose: English text, addresses and figures; fixed weights with Latin letters cut from the variable font
- License: SIL Open Font License 1.1
- Bundled license: `third_party/plus-jakarta-sans-OFL.txt`
- Upstream: https://github.com/tokotype/PlusJakartaSans

## hev-socks5-tunnel

- Purpose: lightweight TUN-to-SOCKS pipe for Tor and PoW device tunnels
- License: MIT
- Bundled license: `third_party/hev-socks5-tunnel-LICENSE.txt`
- Upstream: https://github.com/heiher/hev-socks5-tunnel

## Zeptun

- Version: `1.1.3` at `32f5dde141b125ec0aea732b1c55937e7993b189`
- Purpose: optional native TUN-to-SOCKS processing for Android VPN sessions
- License: MIT
- Bundled license: `third_party/zeptun-LICENSE.txt`
- Build instructions: [Zeptun on Android](core/zeptun/README.md)
- Upstream: https://github.com/Noisemux/zeptun

## WARP core (Aether)

- Purpose: outer WARP / MASQUE / WireGuard hop for the PoW engine
- License: GNU Affero GPL v3
- Bundled license and trademark notice: `core/aether/LICENSE` and `core/aether/TRADEMARK.md`
- Upstream: https://github.com/CluvexStudio/Aether; not affiliated with it
- Changes: **modified** in 2026 for this app (routes, key fetching, health checks, binding to one network adapter)
- Location: `core/aether/` (plus `core/quiche/` for QUIC)
- STUN opener adapted from [CluvexStudio/Aether](https://github.com/CluvexStudio/Aether/blob/88393a60b4976f334446ce59f125fa7426fa4ec7/aether/src/opener.rs)

## Direct core

- License: AGPL-3.0-only, full text in `core/direct/LICENSE`
- Part of this project; its transport primitives are adapted from Aether, whose authors keep their copyright and notices
- Artifact: `libDirect.so`, with a separate Android JNI bridge
- Corresponding source: `core/direct/`, shared transport sources in `core/aether/`,
  and the Android build scripts `core/build-android.ps1` and `core/build-android.sh`

## Cloudflare quiche

- Purpose: QUIC / HTTP/3 used by the WARP MASQUE path
- License: BSD-2-Clause
- Location: `core/quiche/`
- Upstream: https://github.com/cloudflare/quiche

## smoltcp

- Version: `0.12.0`, with one change in `src/socket/tcp.rs`
- Purpose: TCP/IP stack inside the WARP cores
- License: 0BSD
- Location and license: `core/smoltcp/`, `core/smoltcp/LICENSE-0BSD.txt`
- Upstream: https://github.com/smoltcp-rs/smoltcp

## Psiphon tunnel-core

- Purpose: inner circumvention hop for PoW (`psiphontunnel-2.0.44.aar`)
- License: GNU GPL v3
- Bundled AAR: `app/libs/psiphontunnel-2.0.44.aar`
- Upstream: https://github.com/Psiphon-Labs/psiphon-tunnel-core


## Engine 4 (Direct) method

The manual ClientHello fragmentation presets are adapted from [patterniha/Serverless-for-Iran](https://github.com/patterniha/Serverless-for-Iran). The app generates the Xray config in Kotlin.

## ByeDPI

- Version: `v0.17.3` at `7efde1b1296eaaa187b70e951894dde17527489c`
- Purpose: optional loopback SOCKS outbounds for OOB and SNI-aware TLS record fragmentation in Direct
- License: MIT
- Bundled license: `app/src/main/assets/byedpi-LICENSE.txt`
- Build script: `scripts/vendor-byedpi.ps1`
- Upstream: https://github.com/hufrea/byedpi

## OpenVPN for Android

The optional Direct VPN Gate exit uses the unmodified OpenVPN 2 executable and library from [OpenVPN for Android 0.7.69](https://github.com/schwabe/ics-openvpn/releases/tag/v0.7.69). The [corresponding source and build configuration](https://github.com/schwabe/ics-openvpn/tree/v0.7.69) include OpenVPN and its linked dependencies. The release archive digest is pinned in `core/direct/prepare-vpngate.py`. Upstream license texts accompany the app in `assets/licenses/openvpn-android.html`.

### Direct preset license compatibility

The upstream [Serverless-for-Iran GPLv3 license](https://github.com/patterniha/Serverless-for-Iran/blob/main/LICENSE)
and [MITM-DomainFronting GPLv3 license](https://github.com/patterniha/MITM-DomainFronting/blob/main/LICENSE)
remain applicable to any incorporated material from those projects, including
historical Direct preset adaptations. Their original authorship is retained.
[AGPL-3.0 section 13](https://spdx.org/licenses/AGPL-3.0-only.html) permits
combination with GPLv3 without replacing the GPLv3 license on upstream portions.
