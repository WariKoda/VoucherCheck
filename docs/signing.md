# Release Signing

VoucherCheck uses a permanent local Android signing key outside the repository for official GitHub and direct APK releases, while supporting unsigned release builds for F-Droid reproducible builds.

## Release Key Details

- **Default keystore location (local, outside git):** `~/.android/keystores/vouchercheck-release.jks`
- **Key alias:** `vouchercheck`
- **Key algorithm:** RSA 4096-bit
- **Certificate DName:** `CN=WariKoda, O=WariKoda, C=DE`
- **Certificate SHA-256 fingerprint:** `A5:57:3A:9A:C8:5E:C7:29:A1:8A:17:90:26:21:9D:5F:D5:E3:FC:B9:E6:73:61:17:AB:20:A8:5E:8D:48:41:FE`

## Local Signed Release Build

Signed release builds read gitignored `key.properties` at the repository root (never committed):

```properties
storeFile=/path/to/vouchercheck-release.jks
storePassword=...
keyAlias=vouchercheck
keyPassword=...
```

## Unsigned Reproducible Release Build (F-Droid)

To produce an unsigned release APK matching F-Droid's reproducible build environment:

```bash
source scripts/env.sh
./gradlew clean assembleRelease -PunsignedRelease
```

Verify any downloaded release APK against the certificate fingerprint above:

```bash
apksigner verify --print-certs VoucherCheck-release.apk
```

## Backup

Both `~/.android/keystores/vouchercheck-release.jks` and `~/.android/keystores/vouchercheck-release.properties` live outside the repository and are excluded from git (`key.properties` is also listed in `.gitignore`). Keep an encrypted off-machine copy of both files in your password manager or backup drive, because losing the signing key prevents shipping seamless updates to existing APK installations.
