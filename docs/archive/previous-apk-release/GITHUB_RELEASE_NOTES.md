# Historical notes: previous APK-only release

> This archived release text and the SHA-256 values below refer to the earlier public APK-only repository `mike-vpn-apk-prototype`; they are not the build outputs of this current source revision. No APKs are included in this source repository.

## Mike VPN 3.0.0 prototype builds

This is a published **pre-release** for testing, not a production VPN release.

### APKs

- `MikeVPN-consumerRelease.apk` — package `com.mikevpn.client`.
- `MikeVPN-adminDebug.apk` — package `com.mikevpn.client.debug`; includes admin diagnostics.
- Both are version `3.0.0` (`versionCode 3000000`), arm64-v8a only, and signed with the Android debug certificate.

### Validation

- 18 JVM unit tests pass; both Android variants build.
- APK package IDs and signatures checked; 16 KB ZIP alignment passes and packaged native ELF LOAD segments use 16 KB alignment.
- No physical-device integration tests have been performed. VPN transport, DNS leak behavior, IPv4/IPv6, split tunneling, and network handover still require device testing.

Do not use these APKs for sensitive traffic or distribute them as production-signed builds. Public community nodes are not verified as trusted providers. Per-app custom DNS is not implemented; app-level DoH/DoT may bypass domain filtering.

### SHA-256

- Consumer: `41e30029442fd4f44d24c7b681bd8130c41a724204f397a56db2bcb5297a62ab`
- Admin: `0ec24aa68d9ed3bc2c6a1cf1ffb0f9f66621728999161bc29ec4f9d2d7dbdcb6`

Third-party license notices and license texts are included in the APK assets under `assets/licenses/`. The HaGeZi blocklist is fetched at runtime and is not bundled as data in the APK.
