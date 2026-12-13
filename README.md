# VoucherCheck

VoucherCheck is an Android app for checking the balance of several gift cards in
one session. The camera reads card barcodes and can recognize PINs on the device.
The app opens the retailer's balance page in a visible WebView. You solve any
CAPTCHA and submit the retailer's form yourself.

All five screens (provider selection, on-device barcode & PIN scanner, in-app WebView check with autofill/copy bar, balance result, and settings) are implemented. Live selector and physical-card verification on real retailer portals is pending.

## Retailers

The planned catalog covers Lidl, ALDI Süd, ALDI Nord (gift cards and shopping
vouchers), EDEKA, Budni, dm, Woolworth, Action, and Müller. VoucherCheck is
independent of these retailers.

## Privacy

The app processes barcodes and PINs on the device and keeps card details and the
session tally in memory. The retailer receives the details when you use its
balance-check page. Only app preferences persist between sessions. The app
clears WebView cookies and site data when you end the session or start a fresh
process. There is no CAPTCHA automation or automatic form submission.

## Build from source

Use JDK 21, Android SDK Platform 37.1, and Android Build Tools 37.0.0. The paths in
`scripts/env.sh` match the project's local development installation. If your SDK
and JDK live elsewhere, set `JAVA_HOME`, `ANDROID_HOME`, and `PATH` accordingly.

```sh
source scripts/env.sh
./gradlew testDebugUnitTest assembleDebug
```

For an unsigned F-Droid build, check out the matching release tag and build with
the same toolchain used for the published APK.

```sh
./gradlew clean assembleRelease -PunsignedRelease
```

The unsigned APK is written to
`app/build/outputs/apk/release/app-release-unsigned.apk`. For a locally signed
release, create the ignored `key.properties` file as described in
[Release Signing](docs/signing.md) and run `./gradlew assembleRelease`.

## License

GNU General Public License version 3 or later (GPL-3.0-or-later). See [LICENSE](LICENSE)
and [NOTICE](NOTICE).
