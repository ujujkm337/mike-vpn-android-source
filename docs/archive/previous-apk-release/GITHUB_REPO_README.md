# Historical: Mike VPN — prototype APK builds

> This archived document describes the earlier APK-only repository [`mike-vpn-apk-prototype`](https://github.com/ujujkm337/mike-vpn-apk-prototype). Its asset names and SHA-256 values refer to the older published APKs, not the current source tree. This source repository intentionally contains no APKs.

Public release repository for the standalone Mike VPN Android client. This repository distributes APK artifacts only; it does not contain the full Android source tree.

## Release

The APKs are attached to [release `v3.0.0-prototype`](https://github.com/ujujkm337/mike-vpn-apk-prototype/releases/tag/v3.0.0-prototype).

- **Mike VPN — consumerRelease**: package `com.mikevpn.client`, version `3.0.0` (`versionCode` 3000000).
- **Mike VPN Debug — adminDebug**: package `com.mikevpn.client.debug`, version `3.0.0` (`versionCode` 3000000). This build includes admin diagnostics.
- Both APKs include only `arm64-v8a` native libraries.

## Prototype / security status

These are **test builds**, not production releases. Both APKs are signed with the Android debug certificate. Do not treat the consumer APK as a production-signed app or use this unvalidated prototype for sensitive traffic. No physical Android-device integration testing has been completed; VPN transport, DNS leak protection, IPv4/IPv6, split tunneling and network handover remain to be verified on hardware. Public community nodes may be unavailable or untrusted.

User-configurable per-app DNS is not implemented. Apps that use their own DoH/DoT resolver may bypass domain filtering.

## SHA-256

- `MikeVPN-consumerRelease.apk`: `41e30029442fd4f44d24c7b681bd8130c41a724204f397a56db2bcb5297a62ab`
- `MikeVPN-adminDebug.apk`: `0ec24aa68d9ed3bc2c6a1cf1ffb0f9f66621728999161bc29ec4f9d2d7dbdcb6`

## Third-party notices

The APKs contain `assets/licenses/NOTICE.txt` and the applicable license texts. The app fetches the HaGeZi Multi Normal blocklist at runtime; blocklist data is not embedded in these APKs.
