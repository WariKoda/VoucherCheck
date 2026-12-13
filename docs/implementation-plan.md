# VoucherCheck Implementation Plan

> **For agentic workers:** Implement this plan task-by-task in `/home/bdgraue/EIGENES/Apps/VoucherCheck`. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build VoucherCheck v1.0.0, an F-Droid-ready Android app that scans gift card barcodes and scratched-off PINs on-device, prefills the real retailer balance-check page inside a visible WebView, and displays the result and session tally after the user solves any CAPTCHA and submits the form manually.

**Architecture:** Single Gradle module `:app` under package `io.github.warikoda.vouchercheck`. Domain logic (provider catalog, card-number parser, amount parser, status mapper, 5-screen flow state machine, bridge codec, ROI math, OCR digit filter) is pure Kotlin covered by JVM unit tests. The Android layer provides Jetpack Compose UI (5 screens), CameraX with `zxing-cpp` and `Tesseract4Android`, WebView with `androidx.webkit` bridge, and DataStore Preferences. Both barcode scanning and on-device PIN OCR ship together in v1.0.0.

**Tech Stack:** Kotlin 2.5.0 (AGP 9.4.1 built-in Kotlin), Gradle 9.8.1, Jetpack Compose (BOM 2026.12.00), CameraX 1.7.0, `zxing-cpp` 3.2.2, `Tesseract4Android` 4.9.0 (`tessdata_fast` `eng.traineddata`), `androidx.webkit` 1.18.0, DataStore 1.3.0, `kotlinx-serialization` 1.13.0, JUnit 4.13.2.

**References:** `docs/design.md`, `docs/providers-research.md`, `docs/signing.md`.

## Global Constraints

- Run Gradle, SDK, and `adb` commands exclusively with `JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64` and `ANDROID_HOME=/home/bdgraue/Android/Sdk` via `. scripts/env.sh &&`. Never use JDK 25 (system default) and never enable Gradle toolchain auto-provisioning (`jvmToolchain`, foojay plugin).
- Pinned versions: AGP `9.4.1`, Gradle `9.8.1` (distribution SHA-256 `dce76f55f8e251a3a1f130eb120f30b3d271de2b76c9b0729d316b5a1b6dc01f`), Kotlin plugins `2.5.0`, Compose BOM `2026.12.00`, `activity-compose` `1.13.0`, `lifecycle` `2.11.1`, `core-ktx` `1.19.1`, CameraX `1.7.0`, `webkit` `1.18.0`, `datastore-preferences` `1.3.0`, `kotlinx-serialization-json` `1.13.0`, `kotlinx-coroutines-test` `1.11.0`, `io.github.zxing-cpp:android:3.2.2`, `cz.adaptech.tesseract4android:tesseract4android-openmp:4.9.0`, JUnit `4.13.2`, `androidx.test` `ext-junit` `1.3.0`, `runner` `1.7.0`.
- SDK: `compileSdk = 37`, `compileSdkMinor = 1`, `targetSdk = 37`, `minSdk = 26`, Java/Kotlin target 17.
- Repositories: `google()`, `mavenCentral()`, and JitPack restricted via `exclusiveContent` to group `cz.adaptech.tesseract4android`. Zero Google Play Services, Firebase, ML Kit, or analytics artifacts (direct or transitive).
- Package and `applicationId`: `io.github.warikoda.vouchercheck`. Sources under `app/src/main/java/io/github/warikoda/vouchercheck/`, tests under `app/src/test/java/io/github/warikoda/vouchercheck/` and `app/src/androidTest/java/io/github/warikoda/vouchercheck/`.
- License: `GPL-3.0-or-later` (`LICENSE`, SPDX header `// SPDX-License-Identifier: GPL-3.0-or-later` in every Kotlin and JS file). Repository: `https://github.com/WariKoda/VoucherCheck`.
- Zero persistence of card numbers or PINs: never write them to DataStore, files, `Log`, `println`, `console.*`, exception text, `toString()`, clipboard beyond Screen 3, or Autofill. Mask `CardNumber.toString()`, `CardCapture.toString()`, `DigitEntryState.toString()`, and `AppCommand.Fill.toString()`.
- Zero CAPTCHA automation or form submission: `bridge.js` never solves, reads, waits out, or touches CAPTCHAs or honeypots (`captchaInput`, `captchaInput2`), never clicks buttons, never calls `submit()`/`requestSubmit()`, and never calls retailer APIs. Keep the default WebView User-Agent.
- No retailer logos or brand colors; use vector drawables for the app logo and launcher icon, with zero PNG resources.
- Fail hard: invalid profiles, unknown IDs in `ProviderCatalog.byId`, and unknown bridge message types throw exceptions rather than returning fallback values.
- Bilingual UI: English default in `res/values/strings.xml`, German in `res/values-de/strings.xml`, switchable in Settings (`Auto` / `EN` / `DE`). Code identifiers are English.
- Synthetic test data only: never commit real card numbers, real PINs, or keystore credentials.
- Release signing follows `docs/signing.md`: local signed release builds read gitignored `key.properties` when present, while `-PunsignedRelease` produces unsigned F-Droid reproducible builds.

## Review Focus

1. **Stale result guard**: After `Scan next`, the previous card's balance may still sit in the retailer DOM. The bridge must ignore it until a user click or submit occurs after the new `fill`. Test: `BridgeScriptInstrumentedTest.staleResultIsNotReportedBeforeUserAction` (Task 8).
2. **Foreign barcode rejection**: Packaging EANs, promotional QR codes, or oscillating detections between two cards must never advance to Screen 3. Tests: `BarcodeCandidateFilterTest.foreignEanIsIgnored`, `foreignQrCodeIsIgnored`, `changingCandidateResetsStability` (Task 10).
3. **Missing selector recovery**: When a retailer changes its markup, Screen 3 surfaces the copy bar and reason instead of hanging. Tests: `BridgeScriptInstrumentedTest.missingFieldReportsSelectorMissing` (Task 8) and `CheckPageStateTest.selectorMissingShowsCopyBar` (Task 9).
4. **Unreadable amount handling**: Unexpected currency strings (`EUR 25.00`, `25 €`, `-5,00 €`) stay visible verbatim and are tracked separately from the numeric sum. Tests: `AmountParserTest.unexpectedFormatsAreUnreadable` and `SessionTallyTest.unreadableIsCountedSeparately` (Task 5).
5. **Process death, rotation, and session cleanup**: Process death restarts on Home with empty tally and runs complete WebView data cleanup; rotation on Screen 3 keeps the WebView and state intact; `End session` and Settings `Clear now` wipe cookies, DOM storage, cache, form data, and history; `FLAG_SECURE` applies only to Scanner and Check screens and is OFF on Result. Tests: `CheckFlowTest.newFlowStartsAtProviderListWithEmptyTally` (Task 7), `SecureWindowPolicyTest` (Task 12), plus device checks (Task 14).

---

## File Layout

```text
settings.gradle.kts, build.gradle.kts, gradle.properties, gradle/libs.versions.toml, gradle/wrapper/*, gradlew, gradlew.bat
LICENSE, NOTICE, README.md, .gitignore, scripts/env.sh, scripts/check-reproducible.sh, scripts/fdroid-lint.sh
fastlane/metadata/android/{en-US,de-DE}/{title.txt,short_description.txt,full_description.txt,changelogs/1.txt}
fdroid/io.github.warikoda.vouchercheck.yml
app/build.gradle.kts, app/proguard-rules.pro
app/src/main/AndroidManifest.xml
app/src/main/assets/bridge/bridge.js
app/src/main/assets/tessdata/eng.traineddata
app/src/main/res/values/strings.xml, app/src/main/res/values-de/strings.xml
app/src/main/res/drawable/ic_launcher_foreground.xml, ic_vouchercheck_logo.xml
app/src/main/res/mipmap-anydpi/ic_launcher.xml
app/src/main/java/io/github/warikoda/vouchercheck/
  MainActivity.kt                                     Wiring, locale context, WebViewHolder, startup cleanup, FLAG_SECURE
  card/NumberFormat.kt, CardNumber.kt, CardNumberParser.kt, CardCapture.kt, DigitEntryState.kt
  provider/ProviderProfile.kt, ProviderCatalog.kt
  settings/AppSettings.kt, DataStoreAppSettingsStore.kt
  result/EuroAmount.kt, AmountParser.kt, CardStatus.kt, BalanceResult.kt, SessionTally.kt
  flow/CheckFlow.kt, CheckFlowViewModel.kt
  web/BridgeMessages.kt, BridgeScriptFactory.kt, NavigationPolicy.kt, CheckPageState.kt, CheckWebViewController.kt, WebViewHolder.kt
  privacy/SensitiveClipboard.kt, SecureWindow.kt
  scan/RoiMapper.kt, BarcodeCandidateFilter.kt, BarcodeFrameAnalyzer.kt, ScanOverlay.kt, ScannerScreen.kt
  ocr/OcrDigits.kt, TessDataInstaller.kt, TesseractOcrEngine.kt, SuggestionStabilizer.kt, PinOcrAnalyzer.kt
  ui/ProviderListScreen.kt, CheckScreen.kt, CopyBar.kt, ResultScreen.kt, SettingsScreen.kt, DigitPad.kt, Theme.kt
app/src/test/java/io/github/warikoda/vouchercheck/...  JVM unit tests mirroring the source packages
app/src/androidTest/java/io/github/warikoda/vouchercheck/web/BridgeScriptInstrumentedTest.kt
app/src/androidTest/assets/fixtures/lidl_like.html, edeka_like.html, reload_form.html
```

---

### Task 1: Build Scaffold, License, Fastlane Metadata, and F-Droid Recipe

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `gradle/wrapper/gradle-wrapper.properties`, `gradle/wrapper/gradle-wrapper.jar`, `gradlew`, `gradlew.bat`, `LICENSE`, `NOTICE`, `README.md`, `scripts/env.sh`
- Create: `app/build.gradle.kts`, `app/proguard-rules.pro`, `app/src/main/AndroidManifest.xml`, `app/src/main/java/io/github/warikoda/vouchercheck/MainActivity.kt`, `app/src/main/res/values/strings.xml`, `app/src/main/res/values-de/strings.xml`, `app/src/main/res/drawable/ic_launcher_foreground.xml`, `app/src/main/res/drawable/ic_vouchercheck_logo.xml`, `app/src/main/res/mipmap-anydpi/ic_launcher.xml`
- Create: `fastlane/metadata/android/{en-US,de-DE}/{title.txt,short_description.txt,full_description.txt,changelogs/1.txt}`
- Create: `fdroid/io.github.warikoda.vouchercheck.yml`
- Test: `app/src/test/java/io/github/warikoda/vouchercheck/FastlaneMetadataTest.kt`

**Interfaces:**
- Consumes: nothing.
- Produces: JVM test system property `repoRoot`; version catalog aliases `libs.*`; signing hook honoring `-PunsignedRelease` per `docs/signing.md`.

- [ ] **Step 1: Create `scripts/env.sh`, install SDK platform 37.1, and generate Gradle wrapper**

`scripts/env.sh`:
```bash
# System default is JDK 25; AGP 9.4 and F-Droid build servers run JDK 17/21.
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/home/bdgraue/Android/Sdk
export PATH="$JAVA_HOME/bin:$PATH"
```

Run:
```bash
. scripts/env.sh && $ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager "platforms;android-37.1"
S=$(mktemp -d) && curl -sL -o $S/g.zip https://services.gradle.org/distributions/gradle-9.8.1-bin.zip \
 && echo "dce76f55f8e251a3a1f130eb120f30b3d271de2b76c9b0729d316b5a1b6dc01f  $S/g.zip" | sha256sum -c \
 && unzip -q $S/g.zip -d $S && touch settings.gradle.kts \
 && . scripts/env.sh && $S/gradle-9.8.1/bin/gradle wrapper --gradle-version 9.8.1 --distribution-type bin \
    --gradle-distribution-sha256-sum dce76f55f8e251a3a1f130eb120f30b3d271de2b76c9b0729d316b5a1b6dc01f
```
Expected: `sha256sum` prints `OK`; `java -version` reports 21; `gradle/wrapper/gradle-wrapper.properties` pins `gradle-9.8.1-bin.zip` and `distributionSha256Sum`; `$ANDROID_HOME/platforms/android-37.1` exists.

- [ ] **Step 2: Create `gradle/libs.versions.toml`**

```toml
[versions]
agp = "9.4.1"
kotlin = "2.5.0"
composeBom = "2026.12.00"
activityCompose = "1.13.0"
lifecycle = "2.11.1"
coreKtx = "1.19.1"
camerax = "1.7.0"
webkit = "1.18.0"
datastore = "1.3.0"
serialization = "1.13.0"
coroutines = "1.11.0"
zxingCpp = "3.2.2"
tesseract4android = "4.9.0"
junit = "4.13.2"
androidxTestExtJunit = "1.3.0"
androidxTestRunner = "1.7.0"

[libraries]
androidx-core-ktx = { module = "androidx.core:core-ktx", version.ref = "coreKtx" }
androidx-activity-compose = { module = "androidx.activity:activity-compose", version.ref = "activityCompose" }
androidx-lifecycle-runtime-compose = { module = "androidx.lifecycle:lifecycle-runtime-compose", version.ref = "lifecycle" }
androidx-lifecycle-viewmodel-compose = { module = "androidx.lifecycle:lifecycle-viewmodel-compose", version.ref = "lifecycle" }
androidx-compose-bom = { module = "androidx.compose:compose-bom", version.ref = "composeBom" }
androidx-compose-ui = { module = "androidx.compose.ui:ui" }
androidx-compose-foundation = { module = "androidx.compose.foundation:foundation" }
androidx-compose-material3 = { module = "androidx.compose.material3:material3" }
androidx-compose-material-icons-core = { module = "androidx.compose.material:material-icons-core" }
androidx-camera-core = { module = "androidx.camera:camera-core", version.ref = "camerax" }
androidx-camera-camera2 = { module = "androidx.camera:camera-camera2", version.ref = "camerax" }
androidx-camera-lifecycle = { module = "androidx.camera:camera-lifecycle", version.ref = "camerax" }
androidx-camera-view = { module = "androidx.camera:camera-view", version.ref = "camerax" }
androidx-webkit = { module = "androidx.webkit:webkit", version.ref = "webkit" }
androidx-datastore-preferences = { module = "androidx.datastore:datastore-preferences", version.ref = "datastore" }
kotlinx-serialization-json = { module = "org.jetbrains.kotlinx:kotlinx-serialization-json", version.ref = "serialization" }
kotlinx-coroutines-test = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-test", version.ref = "coroutines" }
zxing-cpp = { module = "io.github.zxing-cpp:android", version.ref = "zxingCpp" }
tesseract4android = { module = "cz.adaptech.tesseract4android:tesseract4android-openmp", version.ref = "tesseract4android" }
junit = { module = "junit:junit", version.ref = "junit" }
androidx-test-ext-junit = { module = "androidx.test.ext:junit", version.ref = "androidxTestExtJunit" }
androidx-test-runner = { module = "androidx.test:runner", version.ref = "androidxTestRunner" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
kotlin-serialization = { id = "org.jetbrains.kotlin.plugin.serialization", version.ref = "kotlin" }
```

Omit `kotlin-android`: AGP 9 provides built-in Kotlin and the Compose plugin 2.5.0 selects Kotlin 2.5.0.

- [ ] **Step 3: Write Gradle build files**

- `settings.gradle.kts`: `pluginManagement.repositories { google(); mavenCentral(); gradlePluginPortal() }`, `dependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories { google(); mavenCentral(); exclusiveContent { forRepository { maven { url = uri("https://jitpack.io") } }; filter { includeGroup("cz.adaptech.tesseract4android") } } } }`, `rootProject.name = "VoucherCheck"`, `include(":app")`.
- `build.gradle.kts`: declare the three plugins with `apply false`.
- `gradle.properties`: `org.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8`, `android.useAndroidX=true`.
- `app/build.gradle.kts`:
  - Plugins: `android.application`, `kotlin.compose`, `kotlin.serialization`.
  - `android {}`: `namespace = "io.github.warikoda.vouchercheck"`, `compileSdk = 37`, `compileSdkMinor = 1`, `defaultConfig { applicationId = "io.github.warikoda.vouchercheck"; minSdk = 26; targetSdk = 37; versionCode = 1; versionName = "1.0.0"; testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" }`.
  - `compileOptions`: Java 17 source and target.
  - `buildFeatures { compose = true; buildConfig = true }`.
  - `androidResources { noCompress += "traineddata" }`.
  - `dependenciesInfo { includeInApk = false; includeInBundle = false }`.
  - `testOptions.unitTests.all { it.systemProperty("repoRoot", rootDir.absolutePath) }`.
  - Release signing: load optional gitignored `key.properties` from `rootDir` when `!project.hasProperty("unsignedRelease")` and the file exists (exact key format documented in `docs/signing.md`); otherwise leave `signingConfig = null` for unsigned reproducible F-Droid builds.
  - `buildTypes.release { isMinifyEnabled = true; isShrinkResources = true; isCrunchPngs = false; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro") }`.
  - Outside `android {}`:
    ```kotlin
    // Baseline profiles (baseline.prof/.profm) are non-deterministic in F-Droid reproducible builds.
    tasks.whenTaskAdded {
        if (name.contains("ArtProfile")) {
            enabled = false
        }
    }
    ```
  - Dependencies: Compose BOM, `compose.ui`, `compose.foundation`, `compose.material3`, `compose.material.icons.core`, `activity.compose`, `lifecycle.runtime.compose`, `lifecycle.viewmodel.compose`, `core.ktx`, four CameraX artifacts, `webkit`, `datastore.preferences`, `kotlinx.serialization.json`, `zxing.cpp`, `tesseract4android`; `testImplementation(libs.junit)`, `testImplementation(libs.kotlinx.coroutines.test)`; `androidTestImplementation(libs.androidx.test.ext.junit)`, `androidTestImplementation(libs.androidx.test.runner)`.

- [ ] **Step 4: Create Manifest, Activity placeholder, bilingual strings, and vector logo**

- `AndroidManifest.xml`: permissions `CAMERA`, `INTERNET`; `<uses-feature android:name="android.hardware.camera" android:required="false"/>`; `<application android:allowBackup="false" android:label="@string/app_name" android:icon="@mipmap/ic_launcher" android:theme="@android:style/Theme.Material.Light.NoActionBar">`; exported `MainActivity` with `LAUNCHER` intent filter and `android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden|uiMode|density"`.
- `res/values/strings.xml` (English default) and `res/values-de/strings.xml` (German): `app_name = VoucherCheck`, plus initial resource keys.
- Vector launcher icon (`ic_launcher_foreground.xml`, `ic_launcher.xml`) and top-bar logo (`ic_vouchercheck_logo.xml`). No PNG files.

- [ ] **Step 5: Write failing `FastlaneMetadataTest`**

```kotlin
class FastlaneMetadataTest {
    private val root = File(System.getProperty("repoRoot") ?: error("repoRoot missing"))
    private val locales = listOf("en-US", "de-DE")

    @Test fun titleWithinFDroidLimit() = locales.forEach { assertLength(it, "title.txt", 1, 50) }
    @Test fun shortDescriptionWithinFDroidLimit() = locales.forEach { assertLength(it, "short_description.txt", 1, 80) }
    @Test fun fullDescriptionWithinFDroidLimit() = locales.forEach { assertLength(it, "full_description.txt", 1, 4000) }
    @Test fun changelogForCurrentVersionCodeExists() = locales.forEach { assertLength(it, "changelogs/1.txt", 1, 500) }
    @Test fun fullDescriptionStatesNonAffiliation() {
        assertTrue(read("en-US", "full_description.txt").contains("Not affiliated with any listed retailer."))
        assertTrue(read("de-DE", "full_description.txt").contains("Nicht mit den genannten Händlern verbunden."))
    }
}
```

- [ ] **Step 6: Run test and confirm failure**

Run: `. scripts/env.sh && ./gradlew testDebugUnitTest --tests 'io.github.warikoda.vouchercheck.FastlaneMetadataTest'`
Expected: FAIL because Fastlane files do not exist yet.

- [ ] **Step 7: Write `LICENSE`, `NOTICE`, Fastlane metadata, and F-Droid recipe**

- `LICENSE`: full text of GPL-3.0 (<https://www.gnu.org/licenses/gpl-3.0.txt>).
- `NOTICE`: attributions for `zxing-cpp` (Apache-2.0), `Tesseract4Android` (Apache-2.0), Tesseract 5.5.1, Leptonica 1.85.0, libjpeg v9f, libpng 1.6.48, and `tessdata_fast` (Apache-2.0).
- Fastlane `en-US` and `de-DE`: `title.txt` (`VoucherCheck`), `short_description.txt`, `full_description.txt` (lists the 9 retailers without logos, explains on-device scanning/OCR, zero card storage, manual CAPTCHA/submission, non-affiliation statement, and `NonFreeNet` disclosure), `changelogs/1.txt`.
- `fdroid/io.github.warikoda.vouchercheck.yml`:

```yaml
AntiFeatures:
  NonFreeNet:
    en-US: Checks gift card balances on the retailers' websites.
    de-DE: Fragt Guthaben auf den Webseiten der Händler ab.
Categories:
  - Finance Manager
License: GPL-3.0-or-later
SourceCode: https://github.com/WariKoda/VoucherCheck
IssueTracker: https://github.com/WariKoda/VoucherCheck/issues
AutoName: VoucherCheck
RepoType: git
Repo: https://github.com/WariKoda/VoucherCheck.git
Builds:
  - versionName: 1.0.0
    versionCode: 1
    commit: v1.0.0
    subdir: app
    gradle:
      - yes
    prebuild: echo ""
    scandelete: []
AutoUpdateMode: Version
UpdateCheckMode: Tags
CurrentVersion: 1.0.0
CurrentVersionCode: 1
```

(Pass `-PunsignedRelease` in the build flags or keep `key.properties` absent in F-Droid's clean checkout so `signingConfig` stays `null` automatically.)

- [ ] **Step 8: Run test, debug build, and forbidden-dependency check**

Run:
```bash
. scripts/env.sh && ./gradlew testDebugUnitTest --tests 'io.github.warikoda.vouchercheck.FastlaneMetadataTest' && ./gradlew assembleDebug
. scripts/env.sh && ./gradlew :app:dependencies --configuration releaseRuntimeClasspath | grep -iE "play-services|firebase|mlkit|crashlytics|gms" ; echo "exit=$?"
```
Expected: `BUILD SUCCESSFUL` and `exit=1` (zero forbidden dependencies).

---

### Task 2: Card Number Parser

**Files:**
- Create: `app/src/main/java/io/github/warikoda/vouchercheck/card/NumberFormat.kt`, `CardNumber.kt`, `CardNumberParser.kt`
- Test: `app/src/test/java/io/github/warikoda/vouchercheck/card/CardNumberParserTest.kt`, `CardNumberTest.kt`

**Interfaces:**
- Consumes: nothing.
- Produces:
  - `sealed interface NumberFormat`:
    - `data class Gs1OrPlain(val aiSerialLengths: Map<String, Int>, val acceptAny18DigitPrefixForLength: Int? = null)`
    - `data class FixedPrefixSplit(val prefix: String, val partLengths: List<Int>, val gs1GtinPrefix: String, val gs1SerialAi: String = "21")`
    - `data class Digits(val lengths: Set<Int>)`
    - `data class FreeText(val minLength: Int, val maxLength: Int)`
    - Extension `val NumberFormat.partCount: Int` (`partLengths.size` for `FixedPrefixSplit`, `1` otherwise).
  - `class CardNumber(val parts: List<String>)` with `val joined: String`, `fun lastFour(): String`, `fun masked(): String` (`"•••• " + lastFour()`), `toString() = masked()`, value equality on `parts`.
  - `sealed interface ParseResult { data class Accepted(val number: CardNumber); data class Rejected(val reason: RejectReason) }`
  - `enum class RejectReason { EMPTY, INVALID_CHARACTERS, WRONG_LENGTH, WRONG_PREFIX }`
  - `object CardNumberParser { fun parse(raw: String, format: NumberFormat): ParseResult }`

- [ ] **Step 1: Write failing tests with synthetic data only**

```kotlin
class CardNumberParserTest {
    private val lidl = NumberFormat.Gs1OrPlain(mapOf("90" to 18, "91" to 20))
    private val aldi = NumberFormat.Gs1OrPlain(mapOf("90" to 20, "91" to 20), acceptAny18DigitPrefixForLength = 20)
    private val edeka = NumberFormat.FixedPrefixSplit("4041578", listOf(6, 14), gs1GtinPrefix = "04041578", gs1SerialAi = "21")
    private val budni = NumberFormat.FixedPrefixSplit("40415781", listOf(5, 14), gs1GtinPrefix = "040415781", gs1SerialAi = "21")
    private val dm = NumberFormat.Digits(setOf(8, 24))

    @Test fun lidlAi90HriAndPlainParseTo18Digits() {
        assertAccepted("013900000000000043", CardNumberParser.parse("(01)04067534010000(90)013900000000000043", lidl))
        assertAccepted("013900000000000043", CardNumberParser.parse("010406753401000090013900000000000043", lidl))
        assertAccepted("013900000000000043", CardNumberParser.parse("0104067534010000\u001D90013900000000000043", lidl))
        assertAccepted("013900000000000043", CardNumberParser.parse("0139 0000 0000 0000 43", lidl))
    }

    @Test fun lidlAi91HriAndPlainParseTo20Digits() {
        assertAccepted("80000120123456789012", CardNumberParser.parse("(01)04053868200388(91)80000120123456789012", lidl))
        assertAccepted("80000120123456789012", CardNumberParser.parse("01040538682003889180000120123456789012", lidl))
        assertAccepted("80000120123456789012", CardNumberParser.parse("80000120123456789012", lidl))
    }

    @Test fun lidlMismatchedAiAndLengthIsRejected() {
        assertEquals(ParseResult.Rejected(RejectReason.WRONG_LENGTH), CardNumberParser.parse("0104067534010000901234567890123456", lidl))
        assertEquals(ParseResult.Rejected(RejectReason.WRONG_LENGTH), CardNumberParser.parse("01040675340100009080000120123456789012", lidl))
    }

    @Test fun aldiAcceptsRaw20And38DigitPrefixBarcode() {
        assertAccepted("80000000117100001519", CardNumberParser.parse("8000 0000 1171 0000 1519", aldi))
        assertAccepted("80000000117100001519", CardNumberParser.parse("10000000003502512880000000117100001519", aldi))
    }

    @Test fun edekaParses32DigitGs1And27DigitPrintedAnd20DigitPrefixless() {
        val gs1 = CardNumberParser.parse("01040415781234562112345678901234", edeka) as ParseResult.Accepted
        assertEquals(listOf("123456", "12345678901234"), gs1.number.parts)
        val hri = CardNumberParser.parse("(01)04041578123456(21)12345678901234", edeka) as ParseResult.Accepted
        assertEquals(listOf("123456", "12345678901234"), hri.number.parts)
        val printed = CardNumberParser.parse("404157812345612345678901234", edeka) as ParseResult.Accepted
        assertEquals(listOf("123456", "12345678901234"), printed.number.parts)
        val short = CardNumberParser.parse("12345612345678901234", edeka) as ParseResult.Accepted
        assertEquals(listOf("123456", "12345678901234"), short.number.parts)
    }

    @Test fun edekaWrongPrefixIsRejected() {
        assertEquals(ParseResult.Rejected(RejectReason.WRONG_PREFIX), CardNumberParser.parse("999999912345612345678901234", edeka))
        assertEquals(ParseResult.Rejected(RejectReason.WRONG_PREFIX), CardNumberParser.parse("01999999991234562112345678901234", edeka))
    }

    @Test fun budniParses32DigitGs1And27DigitPrinted() {
        val gs1 = CardNumberParser.parse("01040415781123452112345678901234", budni) as ParseResult.Accepted
        assertEquals(listOf("12345", "12345678901234"), gs1.number.parts)
        val printed = CardNumberParser.parse("404157811234512345678901234", budni) as ParseResult.Accepted
        assertEquals(listOf("12345", "12345678901234"), printed.number.parts)
    }

    @Test fun dmAccepts8And24Digits() {
        assertAccepted("12345678", CardNumberParser.parse("12345678", dm))
        assertAccepted("905100123456789012345678", CardNumberParser.parse("905100123456789012345678", dm))
        assertEquals(ParseResult.Rejected(RejectReason.WRONG_LENGTH), CardNumberParser.parse("1234567890", dm))
    }

    @Test fun lettersAndEmptyRejectedForDigitFormats() {
        assertEquals(ParseResult.Rejected(RejectReason.INVALID_CHARACTERS), CardNumberParser.parse("12AB", dm))
        assertEquals(ParseResult.Rejected(RejectReason.EMPTY), CardNumberParser.parse("  ", dm))
    }

    @Test fun freeTextStripsWhitespaceOnly() {
        assertAccepted("AB12CD34", CardNumberParser.parse(" AB12 CD34 ", NumberFormat.FreeText(4, 40)))
        assertEquals(ParseResult.Rejected(RejectReason.WRONG_LENGTH), CardNumberParser.parse("AB1", NumberFormat.FreeText(4, 40)))
    }
}

class CardNumberTest {
    @Test fun toStringNeverRevealsDigits() {
        val n = CardNumber(listOf("013900000000000043"))
        assertEquals("•••• 0043", n.toString())
        assertFalse(n.toString().contains("0139000"))
    }
    @Test fun lastFourSpansParts() = assertEquals("1234", CardNumber(listOf("123456", "12345678901234")).lastFour())
}
```

- [ ] **Step 2: Run tests to confirm failure, then implement `NumberFormat`, `CardNumber`, `CardNumberParser`**

Digit-format preprocessing: empty after `trim()` -> `EMPTY`; allow digits, whitespace, `(`, `)`, `\u001D`, anything else -> `INVALID_CHARACTERS`; keep digits only.

- `Gs1OrPlain`:
  1. If `digits.length in aiSerialLengths.values` -> accept as single part.
  2. If `digits.startsWith("01")` and `digits.length > 18`: let `ai = digits.substring(16, 18)` and `serial = digits.substring(18)`. If `aiSerialLengths[ai] == serial.length` -> accept `serial`.
  3. If `acceptAny18DigitPrefixForLength != null && digits.length == 18 + acceptAny18DigitPrefixForLength` -> accept `digits.substring(18)`.
  4. Otherwise `WRONG_LENGTH`.
- `FixedPrefixSplit`:
  1. Let `part1Len = partLengths[0]`, `part2Len = partLengths[1]`, `totalParts = partLengths.sum()`.
  2. **32-digit GS1-128** (`digits.length == 2 + gs1GtinPrefix.length + part1Len + gs1SerialAi.length + part2Len`): verify `digits.startsWith("01")`, prefix `gs1GtinPrefix` at index `2`, and `gs1SerialAi` immediately after `part1`; if prefix or AI differs -> `WRONG_PREFIX`, otherwise return `listOf(part1, part2)`.
  3. **27-digit printed** (`digits.length == prefix.length + totalParts`): verify `digits.startsWith(prefix)` (else `WRONG_PREFIX`) and split remainder by `partLengths`.
  4. **Prefixless** (`digits.length == totalParts`): split directly by `partLengths`.
  5. Otherwise `WRONG_LENGTH`.
- `Digits`: length in `lengths`, else `WRONG_LENGTH`.
- `FreeText`: remove whitespace, length in `minLength..maxLength`, else `WRONG_LENGTH`.

- [ ] **Step 3: Verify tests pass**

Run: `. scripts/env.sh && ./gradlew testDebugUnitTest --tests 'io.github.warikoda.vouchercheck.card.*'`
Expected: PASS.

---

### Task 3: Provider Profiles and Catalog

**Files:**
- Create: `app/src/main/java/io/github/warikoda/vouchercheck/provider/ProviderProfile.kt`, `ProviderCatalog.kt`
- Test: `app/src/test/java/io/github/warikoda/vouchercheck/provider/ProviderProfileTest.kt`, `ProviderCatalogTest.kt`

**Interfaces:**
- Consumes: `NumberFormat`, `NumberFormat.partCount` (Task 2).
- Produces:
  - `data class RelRect(val left: Float, val top: Float, val right: Float, val bottom: Float)` (`init` enforces `0f <= left < right <= 1f` and `0f <= top < bottom <= 1f`).
  - `enum class PinHintPosition { ABOVE_BARCODE_RIGHT, BELOW_BARCODE, FREE_CROP, NONE }`
  - `data class ScanLayoutSpec(val barcodeRegion: RelRect, val pinRegion: RelRect?, val pinHint: PinHintPosition, val numberTextRegion: RelRect?)`
  - `data class CardSpec(val numberFormat: NumberFormat, val pinLength: Int?, val confirmScannedNumber: Boolean)` with `val requiresPin: Boolean`
  - `@Serializable enum class BridgeErrorKind { @SerialName("validation") VALIDATION, @SerialName("connection") CONNECTION, @SerialName("captcha") CAPTCHA }`
  - `@Serializable data class LabeledTableBalance(val rowSelector: String, val labelSelector: String, val labelContains: String, val valueSelector: String)`
  - `data class ResultSelectors(val container: String, val balance: String?, val labeledTableBalance: LabeledTableBalance? = null, val status: String? = null, val expires: String? = null)` (`init` requires `(balance != null) xor (labeledTableBalance != null)`).
  - `data class WebFormSpec(val numberFields: List<String>, val pinField: String?, val result: ResultSelectors?, val errors: Map<BridgeErrorKind, String>)`
  - `enum class VerificationState { VERIFIED_DOM, SELECTORS_UNVERIFIED, COPY_BAR_ONLY }`
  - `data class ProviderProfile(val id: String, val displayName: String, val checkUrl: String, val allowedOriginRules: Set<String>, val navigationHosts: Set<String>, val thirdPartyCookies: Boolean, val card: CardSpec, val scan: ScanLayoutSpec, val webForm: WebFormSpec?, val verification: VerificationState)`
  - `object ProviderCatalog { val all: List<ProviderProfile>; val allIds: Set<String>; fun byId(id: String): ProviderProfile }` (`byId` throws `NoSuchElementException`).

No `CustomProvider.kt` in v1.0.0; custom URLs are deferred to Roadmap.

- [ ] **Step 1: Write failing tests for profile invariants and catalog entries**

Verify:
- `ProviderProfile` invariants: `checkUrl` starts with `https://`, its origin is in `allowedOriginRules`, `navigationHosts` is non-empty, `(webForm == null) == (verification == COPY_BAR_ONLY)`, `numberFields.size == card.numberFormat.partCount`, `(pinField != null) == card.requiresPin`, `(scan.pinRegion != null) == card.requiresPin`, `pinLength == null || pinLength in 3..8`.
- `ProviderCatalog.all.map { it.id }` equals `listOf("lidl", "aldi", "aldi_nord_einkauf", "action", "woolworth", "edeka", "budni", "dm", "mueller")`.
- `ProviderCatalog.byId("kaufland")` throws `NoSuchElementException`; excluded retailers (`kaufland`, `penny`, `rewe`, `netto`, `norma`, `kik`, `tedi`, `rossmann`) are absent.
- Selectors match `docs/providers-research.md` for Lidl, EDEKA (`#cardNumber1`, `#cardNumber2`, `#pin`, `.remaining-balance .amount`, `.expiry-date`, `.status`, `.error-message`), Budni (`#cardNumber1`, `#cardNumber2`, no PIN), ALDI Gift Card (`input[name="cardnumberfield"]`, `input[name="pin"]`, `#response` labeled table lookup, `thirdPartyCookies = true`), dm (`#credit-checker-printedCreditKey-input`, `#credit-checker-verificationCode-input`, `[data-dmid="credit-checker-balance-value"]`), and Woolworth (`input[name="tx_woolworthvoucher_search[search][voucherNumber]"]`).
- All 6 profiles with starting selectors start as `SELECTORS_UNVERIFIED`; `aldi_nord_einkauf`, `action`, `mueller` start as `COPY_BAR_ONLY`.

- [ ] **Step 2: Implement `ProviderProfile` and `ProviderCatalog`**

Starting scan regions (refined during device testing in Task 14):
- `ABOVE_BARCODE_RIGHT`: `barcodeRegion = RelRect(0.04f, 0.28f, 0.96f, 0.72f)`, `pinRegion = RelRect(0.60f, 0.04f, 0.96f, 0.30f)`
- `BELOW_BARCODE`: `barcodeRegion = RelRect(0.04f, 0.20f, 0.96f, 0.62f)`, `pinRegion = RelRect(0.04f, 0.66f, 0.60f, 0.94f)`
- `FREE_CROP`: `barcodeRegion = RelRect(0.04f, 0.25f, 0.96f, 0.75f)`, `pinRegion = RelRect(0.30f, 0.35f, 0.70f, 0.65f)`, Müller adds `numberTextRegion = RelRect(0.10f, 0.55f, 0.90f, 0.80f)`
- `NONE`: `barcodeRegion = RelRect(0.04f, 0.25f, 0.96f, 0.75f)`, `pinRegion = null`

| ID | Display Name | Format | PIN | `pinHint` | `confirm` | Starting `webForm` / `verification` |
|---|---|---|---|---|---|---|
| `lidl` | Lidl | `Gs1OrPlain({"90":18, "91":20})` | 4 | `ABOVE_BARCODE_RIGHT` | false | `.AGiftyBalanceCheck__input-card-number input`, `.AGiftyBalanceCheck__input-pin input`, `.AGiftyBalanceCheck__results`, balance/status/expires, 3 error classes / `SELECTORS_UNVERIFIED` |
| `aldi` | ALDI Süd & Nord | `Gs1OrPlain({"90":20, "91":20}, acceptAny18DigitPrefixForLength=20)` | 4 | `ABOVE_BARCODE_RIGHT` | false | `input[name="cardnumberfield"]`, `input[name="pin"]`, `#response` + `LabeledTableBalance("#response tr", ".label", "Guthaben", ".wert")` / `SELECTORS_UNVERIFIED`; `thirdPartyCookies = true` |
| `aldi_nord_einkauf` | ALDI Nord Shopping Voucher | `FreeText(8, 30)` | 4 | `ABOVE_BARCODE_RIGHT` | true | `null` / `COPY_BAR_ONLY` |
| `action` | Action | `FreeText(8, 30)` | – | `NONE` | true | `null` / `COPY_BAR_ONLY` |
| `woolworth` | Woolworth | `FreeText(4, 30)` | – | `NONE` | true | `input[name="tx_woolworthvoucher_search[search][voucherNumber]"]`, `result = null` / `SELECTORS_UNVERIFIED` |
| `edeka` | EDEKA & Marktkauf | `FixedPrefixSplit("4041578", [6, 14], "04041578", "21")` | 4 | `BELOW_BARCODE` | false | `#cardNumber1`, `#cardNumber2`, `#pin`, `.result-wrapper`, `.remaining-balance .amount`, `.status`, `.expiry-date`, error `.error-message` / `SELECTORS_UNVERIFIED` |
| `budni` | Budni | `FixedPrefixSplit("40415781", [5, 14], "040415781", "21")` | – | `NONE` | false | `#cardNumber1`, `#cardNumber2`, `pinField = null`, `.result-wrapper`, `.remaining-balance .amount`, `.status`, `.expiry-date`, error `.error-message` / `SELECTORS_UNVERIFIED` |
| `dm` | dm | `Digits({8, 24})` | 4 | `FREE_CROP` | false | `#credit-checker-printedCreditKey-input`, `#credit-checker-verificationCode-input`, `[data-dmid="credit-checker-banner-balance-positive-content"]`, `[data-dmid="credit-checker-balance-value"]`, error `[data-dmid="credit-checker-banner-balance-error-content"]` / `SELECTORS_UNVERIFIED` |
| `mueller` | Müller | `Digits({16})` | 4 | `FREE_CROP` | true | `null` / `COPY_BAR_ONLY` |

- [ ] **Step 3: Verify tests pass**

Run: `. scripts/env.sh && ./gradlew testDebugUnitTest --tests 'io.github.warikoda.vouchercheck.provider.*'`
Expected: PASS.

---

### Task 4: App Settings in DataStore

**Files:**
- Create: `app/src/main/java/io/github/warikoda/vouchercheck/settings/AppSettings.kt`, `DataStoreAppSettingsStore.kt`
- Test: `app/src/test/java/io/github/warikoda/vouchercheck/settings/DataStoreAppSettingsStoreTest.kt`, `AppSettingsTest.kt`

**Interfaces:**
- Consumes: `ProviderCatalog`, `ProviderProfile` (Task 3).
- Produces:
  - `enum class ThemeMode { AUTO, LIGHT, DARK }`
  - `enum class AppLanguage { AUTO, EN, DE }`
  - `data class AppSettings(val themeMode: ThemeMode = ThemeMode.AUTO, val appLanguage: AppLanguage = AppLanguage.AUTO, val activeProviderIds: Set<String> = ProviderCatalog.allIds, val screenProtectionEnabled: Boolean = true, val autoReadPinOcr: Boolean = true)` with `fun activeProfiles(): List<ProviderProfile>` (returns enabled built-in providers in `ProviderCatalog.all` order, skipping unknown IDs).
  - `interface AppSettingsStore { val settings: Flow<AppSettings>; suspend fun setThemeMode(mode: ThemeMode); suspend fun setAppLanguage(language: AppLanguage); suspend fun setProviderActive(id: String, active: Boolean); suspend fun setScreenProtection(enabled: Boolean); suspend fun setAutoReadPinOcr(enabled: Boolean) }`
  - `class DataStoreAppSettingsStore(private val dataStore: DataStore<Preferences>) : AppSettingsStore`
  - `val Context.appSettingsDataStore: DataStore<Preferences>` via `preferencesDataStore(name = "app_settings")`.

- [ ] **Step 1: Write failing tests**

Test:
- First launch defaults: `ThemeMode.AUTO`, `AppLanguage.AUTO`, all 9 built-in provider IDs active, `screenProtectionEnabled = true`, `autoReadPinOcr = true`.
- Toggling a single built-in provider off persists the remaining 8 IDs; toggling all off yields an empty `activeProfiles()` list (distinguishing an explicitly empty set from an unset key).
- Updating `themeMode`, `appLanguage`, `screenProtectionEnabled`, and `autoReadPinOcr` persists across reads.
- Unknown stored provider IDs are filtered out safely in `activeProfiles()`.

- [ ] **Step 2: Implement `AppSettings` and `DataStoreAppSettingsStore`**, verify tests pass.

Keys: `stringPreferencesKey("theme_mode")`, `stringPreferencesKey("app_language")`, `stringSetPreferencesKey("active_provider_ids")`, `booleanPreferencesKey("screen_protection_enabled")`, `booleanPreferencesKey("auto_read_pin_ocr")`.

Run: `. scripts/env.sh && ./gradlew testDebugUnitTest --tests 'io.github.warikoda.vouchercheck.settings.*'`
Expected: PASS.

---

### Task 5: Balance Amount, Card Status, and Session Tally

**Files:**
- Create: `app/src/main/java/io/github/warikoda/vouchercheck/result/EuroAmount.kt`, `AmountParser.kt`, `CardStatus.kt`, `BalanceResult.kt`, `SessionTally.kt`
- Test: `app/src/test/java/io/github/warikoda/vouchercheck/result/AmountParserTest.kt`, `CardStatusTest.kt`, `SessionTallyTest.kt`

**Interfaces:**
- Consumes: nothing.
- Produces:
  - `data class EuroAmount(val cents: Long)` with `fun format(): String` (German format `1.234,56 €`), `operator fun plus(other: EuroAmount): EuroAmount`, `companion val ZERO`.
  - `sealed interface AmountParse { data class Parsed(val amount: EuroAmount); data class Unreadable(val raw: String) }`
  - `object AmountParser { fun parse(raw: String): AmountParse }`
  - `enum class CardStatus { ACTIVE, INACTIVE, EXPIRED, OTHER }`, `object StatusMapper { fun map(raw: String): CardStatus }`
  - `data class BalanceResult(val providerId: String, val maskedNumber: String, val amount: AmountParse, val statusRaw: String?, val expiresRaw: String?)` with `val status: CardStatus?`
  - `data class SessionTally(val cardCount: Int, val sum: EuroAmount, val unreadableCount: Int)` with `fun add(result: BalanceResult): SessionTally`, `companion val EMPTY`.

- [ ] **Step 1: Write failing tests and implement**

`AmountParser`: trim input, normalize `\u00A0` to space, strip currency token `€` or `EUR` once at start or end, require `^(\d{1,3}(\.\d{3})+|\d+),\d{2}$`; otherwise return `AmountParse.Unreadable(raw)` with the original string intact. `StatusMapper`: exact trimmed matches for `Aktiv`, `Inaktiv`, `Abgelaufen`; all other strings (including `Ready, not redeemed`) map to `CardStatus.OTHER` and render verbatim.

Run: `. scripts/env.sh && ./gradlew testDebugUnitTest --tests 'io.github.warikoda.vouchercheck.result.*'`
Expected: PASS.

---

### Task 6: Masked Card Capture and 1-Tap Digit Entry

**Files:**
- Create: `app/src/main/java/io/github/warikoda/vouchercheck/card/CardCapture.kt`, `DigitEntryState.kt`
- Test: `app/src/test/java/io/github/warikoda/vouchercheck/card/CardCaptureTest.kt`, `DigitEntryStateTest.kt`

**Interfaces:**
- Consumes: `CardNumber` (Task 2).
- Produces:
  - `class CardCapture(val number: CardNumber, val pin: String?)`; `init` requires `pin == null || (pin.isNotEmpty() && pin.all(Char::isDigit))`; `toString()` returns `"CardCapture(•••• 0043, pin=****)"` or `pin=none`.
  - `data class DigitEntryState(val length: Int, val digits: List<Char?>, val selected: Int)` with `empty(length)`, `fromSuggestion(length, suggestion)`, `select(index)`, `input(digit)`, `backspace()`, `isComplete`, `value()`, masked `toString()`.

- [ ] **Step 1: Write failing tests (synthetic PINs only: `1234`, `4242`, `4248`, `0000`)**

```kotlin
class DigitEntryStateTest {
    @Test fun typingFillsLeftToRight() {
        val s = "1234".fold(DigitEntryState.empty(4)) { acc, c -> acc.input(c) }
        assertTrue(s.isComplete); assertEquals("1234", s.value())
    }
    @Test fun oneTapCorrectionReplacesSelectedDigit() {
        val s = DigitEntryState.fromSuggestion(4, "4248").select(3).input('2')
        assertEquals("4242", s.value())
    }
    @Test fun afterCorrectionSelectionMovesToNextEmpty() {
        val s = DigitEntryState.empty(4).input('1').input('2').select(0).input('9')
        assertEquals(2, s.selected)
    }
    @Test fun wrongLengthSuggestionStartsEmpty() = assertEquals(DigitEntryState.empty(4), DigitEntryState.fromSuggestion(4, "42421"))
    @Test fun nonDigitThrows() { assertThrows(IllegalArgumentException::class.java) { DigitEntryState.empty(4).input('a') } }
    @Test fun incompleteValueThrows() { assertThrows(IllegalStateException::class.java) { DigitEntryState.empty(4).input('1').value() } }
    @Test fun toStringHidesDigits() = assertFalse(DigitEntryState.fromSuggestion(4, "4242").toString().contains("4242"))
}

class CardCaptureTest {
    @Test fun toStringIsMasked() = assertEquals("CardCapture(•••• 0043, pin=****)", CardCapture(CardNumber(listOf("013900000000000043")), "1234").toString())
    @Test fun letterPinThrows() { assertThrows(IllegalArgumentException::class.java) { CardCapture(CardNumber(listOf("12345678")), "12a4") } }
}
```

- [ ] **Step 2: Implement and verify tests pass**

Run: `. scripts/env.sh && ./gradlew testDebugUnitTest --tests 'io.github.warikoda.vouchercheck.card.*'`
Expected: PASS.

---

### Task 7: 5-Screen Flow State Machine

**Files:**
- Create: `app/src/main/java/io/github/warikoda/vouchercheck/flow/CheckFlow.kt`, `CheckFlowViewModel.kt`
- Test: `app/src/test/java/io/github/warikoda/vouchercheck/flow/CheckFlowTest.kt`

**Interfaces:**
- Consumes: `CardCapture` (Task 6), `BalanceResult`, `SessionTally` (Task 5), `AppSettingsStore`, `AppSettings` (Task 4).
- Produces:
  - `sealed interface Screen`:
    - `data object ProviderList : Screen`
    - `data class Scanner(val providerId: String) : Screen`
    - `data class Check(val providerId: String, val capture: CardCapture) : Screen`
    - `data class Result(val providerId: String, val result: BalanceResult) : Screen`
    - `data object Settings : Screen`
  - `data class FlowState(val screen: Screen, val tally: SessionTally)`
  - `class CheckFlow`: `state: StateFlow<FlowState>`, `openSettings()`, `chooseProvider(id)`, `captured(capture)`, `resultReceived(providerId, result): Boolean`, `scanNext()`, `switchProvider()`, `back(): Boolean`, `endSession()`.
  - `class CheckFlowViewModel(val settingsStore: AppSettingsStore) : ViewModel`: `flow = CheckFlow()`, `settings: StateFlow<AppSettings>`, plus setter helpers forwarding to `settingsStore`. No `SavedStateHandle` so card captures never survive process death.

- [ ] **Step 1: Write failing tests**

Cover:
- Initial state is `FlowState(Screen.ProviderList, SessionTally.EMPTY)`.
- `ProviderList -> Settings -> back() -> ProviderList` preserves `tally`.
- `ProviderList -> Scanner -> Check -> Result` increments `tally`; `scanNext()` returns to `Scanner(providerId)` dropping `capture`; `switchProvider()` returns to `ProviderList` keeping `tally`.
- `back()` from `Check` returns to `Scanner` and discards `capture`; `back()` from `Result` or `Scanner` returns to `ProviderList`; `back()` from `ProviderList` returns `false`.
- Late `resultReceived` outside matching `Check(providerId, ...)` returns `false` without mutating state.
- `endSession()` resets screen to `ProviderList` and tally to `SessionTally.EMPTY`.
- Illegal transitions (e.g. `captured` outside `Scanner`, `openSettings` from `Check`) throw `IllegalStateException`.

- [ ] **Step 2: Implement and verify tests pass**

Run: `. scripts/env.sh && ./gradlew testDebugUnitTest --tests 'io.github.warikoda.vouchercheck.flow.*'`
Expected: PASS.

---

### Task 8: Bridge Protocol and Page Script (`bridge.js`)

**Files:**
- Create: `app/src/main/java/io/github/warikoda/vouchercheck/web/BridgeMessages.kt`, `BridgeScriptFactory.kt`, `app/src/main/assets/bridge/bridge.js`
- Create: `app/src/androidTest/assets/fixtures/lidl_like.html`, `edeka_like.html`, `reload_form.html`
- Test: `app/src/test/java/io/github/warikoda/vouchercheck/web/BridgeCodecTest.kt`, `BridgeScriptFactoryTest.kt`, `BridgeScriptAssetTest.kt`
- Test: `app/src/androidTest/java/io/github/warikoda/vouchercheck/web/BridgeScriptInstrumentedTest.kt`

**Interfaces:**
- Consumes: `WebFormSpec`, `ResultSelectors`, `LabeledTableBalance`, `BridgeErrorKind` (Task 3).
- Produces:
  - `@Serializable sealed interface PageMessage`: `Ready("ready")`, `Filled("filled", fieldCount)`, `ResultFound("result", balance, status, expires, trigger)`, `NoResult("noResult")`, `PageError("error", kind, text)`, `SelectorMissing("selectorMissing", selector)`.
  - `@Serializable enum class ResultTrigger`: `MUTATION("mutation")`, `LOAD("load")`, `MANUAL("manual")`.
  - `@Serializable sealed interface AppCommand`: `Fill("fill", parts, pin, collectOnLoad)` (masked `toString()`), `ReadResult("readResult")`.
  - `object BridgeCodec { fun decodePage(text: String): PageMessage; fun encode(command: AppCommand): String }` using `Json { classDiscriminator = "type" }`.
  - `@Serializable data class BridgeConfig(val numberFields: List<String>, val pinField: String?, val resultContainer: String?, val resultBalance: String?, val labeledTableBalance: LabeledTableBalance?, val resultStatus: String?, val resultExpires: String?, val errors: Map<BridgeErrorKind, String>, val waitTimeoutMs: Int)`
  - `object BridgeScriptFactory { const val OBJECT_NAME = "VoucherCheckBridge"; const val CONFIG_PLACEHOLDER = "\"__VC_CONFIG__\""; fun configFor(spec: WebFormSpec, waitTimeoutMs: Int = 15_000): BridgeConfig; fun build(template: String, spec: WebFormSpec, waitTimeoutMs: Int = 15_000): String }`.

- [ ] **Step 1: Write failing JVM tests**

Include `BridgeScriptAssetTest`:
- Confirms `"__VC_CONFIG__"` appears exactly once in `bridge.js`.
- Asserts `bridge.js` contains none of `console.`, `.click(`, `.submit(`, `requestSubmit`, `dispatchEvent(new MouseEvent`, `fetch(`, `XMLHttpRequest`.
- Asserts `bridge.js` never mentions `captcha` or `honeypot` (case-insensitive).

- [ ] **Step 2: Implement Kotlin codec/factory and `bridge.js`**

`bridge.js` behavior:
1. `const CONFIG = "__VC_CONFIG__";` guard via `window.__vcBridgeInstalled`; exit immediately if `window.VoucherCheckBridge` is absent.
2. After `DOMContentLoaded`, observe `document` until all `numberFields` (and `pinField`, if set) exist; emit `selectorMissing` after `waitTimeoutMs`, otherwise `ready`.
3. `VoucherCheckBridge.onmessage`:
   - `fill`: if `collectOnLoad` and a visible non-empty balance exists (via `resultBalance` or `labeledTableBalance`), emit `result` with `"trigger":"load"`. Otherwise write inputs using `Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value").set.call(el, v)`, dispatch bubbling `input` and `change`, scroll the first input to center, reset `armed = false`, emit `filled`.
   - `readResult`: emit `result` (`"trigger":"manual"`) if a visible balance exists, else `noResult`.
4. Attach passive capture-phase `click` and `submit` listeners that only set `armed = true`.
5. `MutationObserver` on `resultContainer` (falling back to `document.body` for SPA route switches such as EDEKA `/guthabenabfrage` -> `/saldo`): when `armed` and balance is visible and non-empty (`el.getClientRects().length > 0`), emit `result` once (`"trigger":"mutation"`) and set `armed = false`; when `armed` and an error selector is visible and non-empty, emit `error`.

- [ ] **Step 3: Write fixtures (`lidl_like.html`, `edeka_like.html`, `reload_form.html`) and `BridgeScriptInstrumentedTest`**

Tests:
1. `fillsFieldsAfterReady` (Lidl fixture)
2. `fillsEdekaSplitFieldsAndReadsSaldoRoute` (EDEKA fixture: `#cardNumber1`, `#cardNumber2`, `#pin` filled; `captchaInput` and `captchaInput2` remain empty; manual button click transitions to `.result-wrapper` / `.remaining-balance .amount` / `.expiry-date` / `.status`)
3. `resultAfterUserClickIsReported`
4. `staleResultIsNotReportedBeforeUserAction` (`?prefilled=1`, waits 2 s, asserts no `ResultFound`)
5. `missingFieldReportsSelectorMissing` (`?nofields=1`, `waitTimeoutMs = 500`)
6. `reloadedPageWithResultIsCollectedOnLoad` (`reload_form.html`, `collectOnLoad = true`)
7. `manualReadWithoutResultReportsNoResult`
8. `secondCardOnSamePageIsFilledWithoutReload`

Run:
```bash
. scripts/env.sh && ./gradlew testDebugUnitTest --tests 'io.github.warikoda.vouchercheck.web.*'
. scripts/env.sh && ./gradlew connectedDebugAndroidTest --tests 'io.github.warikoda.vouchercheck.web.BridgeScriptInstrumentedTest'
```
Expected: all JVM and 8 instrumentation tests PASS.

---

### Task 9: Check Screen, WebView Lifecycle, Complete Session Cleanup, and Copy Bar

**Files:**
- Create: `app/src/main/java/io/github/warikoda/vouchercheck/web/NavigationPolicy.kt`, `CheckPageState.kt`, `CheckWebViewController.kt`, `WebViewHolder.kt`
- Create: `app/src/main/java/io/github/warikoda/vouchercheck/privacy/SensitiveClipboard.kt`, `SecureWindow.kt`
- Create: `app/src/main/java/io/github/warikoda/vouchercheck/ui/CheckScreen.kt`, `CopyBar.kt`
- Test: `app/src/test/java/io/github/warikoda/vouchercheck/web/NavigationPolicyTest.kt`, `CheckPageStateTest.kt`

**Interfaces:**
- Consumes: `ProviderProfile` (Task 3), `CardCapture` (Task 6), `PageMessage`, `AppCommand`, `BridgeCodec`, `BridgeScriptFactory` (Task 8), `BalanceResult`, `AmountParser` (Task 5).
- Produces:
  - `NavigationPolicy.decide(url, isMainFrame, navigationHosts): NavigationDecision` (`ALLOW`, `ASK_OPEN_EXTERNALLY`, `BLOCK`).
  - `CheckPageState` and `CopyBarReason` (`NO_SELECTORS`, `SELECTORS_UNVERIFIED`, `SELECTOR_MISSING`, `WEBVIEW_UNSUPPORTED`, `UNEXPECTED_MESSAGE`).
  - `CheckWebViewController(webView, profile)` scoped to one provider session (`attach`, `startCard`, `requestResult`, `detach`, `bridgeSupported`).
  - `WebViewHolder(activity)`: holds the single activity-scoped `WebView`, exposes `controllerFor(profile)`, `releaseController()`, and **`clearAllWebViewData()`** which:
    1. Calls `releaseController()` and loads `about:blank`.
    2. Calls `CookieManager.getInstance().removeAllCookies(null)` followed by `CookieManager.getInstance().flush()`.
    3. Calls `WebStorage.getInstance().deleteAllData()`.
    4. Calls `webView.clearCache(true)`, `webView.clearFormData()`, and `webView.clearHistory()`.
  - `SensitiveClipboard.copy(context, label, text)` (sets `ClipDescription.EXTRA_IS_SENSITIVE` on API 33+) and `clearIfOwned(context)`.
  - `SecureWindowPolicy.shouldProtect(screen: Screen, settingEnabled: Boolean): Boolean`: returns `settingEnabled && (screen is Screen.Scanner || screen is Screen.Check)` — always `false` on `Screen.Result`, `Screen.ProviderList`, and `Screen.Settings`.
  - `@Composable fun SecureWindow(enabled: Boolean)` toggling `WindowManager.LayoutParams.FLAG_SECURE` via `DisposableEffect`.
  - `@Composable fun CheckScreen(...)` and `@Composable fun CopyBar(...)`.

- [ ] **Step 1: Write failing JVM tests for `NavigationPolicy`, `CheckPageState`, and `SecureWindowPolicy`**

Confirm `SecureWindowPolicy.shouldProtect` returns:
- `true` for `Screen.Scanner` and `Screen.Check` when `settingEnabled = true`.
- `false` for `Screen.Result`, `Screen.ProviderList`, and `Screen.Settings` even when `settingEnabled = true`.
- `false` for all 5 screens when `settingEnabled = false`.

- [ ] **Step 2: Implement pure Kotlin classes and Android WebView/Compose components**

Configure `WebViewHolder`: `javaScriptEnabled = true`, `domStorageEnabled = true`, `allowFileAccess = false`, `setSupportMultipleWindows(false)`, `saveFormData = false`, `mediaPlaybackRequiresUserGesture = true`, `importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS`, `WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)`.

`CheckScreen`:
- Top bar with `profile.displayName` and `capture.number.masked()`.
- Instruction banner telling the user to solve the CAPTCHA and submit on the retailer page.
- `CopyBar` when `showCopyBar` is true; `SensitiveClipboard.clearIfOwned` in `DisposableEffect` `onDispose`.
- `Read result` button (`requestResult()`, Snackbar when `NoResult`) or `Enter balance manually` dialog when `verification == COPY_BAR_ONLY`.

- [ ] **Step 3: Build and verify tests pass**

Run: `. scripts/env.sh && ./gradlew testDebugUnitTest assembleDebug`
Expected: `BUILD SUCCESSFUL`.

---

### Task 10: On-Device PIN OCR Engine (`Tesseract4Android` + `tessdata_fast`)

**Files:**
- Create: `app/src/main/assets/tessdata/eng.traineddata`
- Create: `app/src/main/java/io/github/warikoda/vouchercheck/ocr/OcrDigits.kt`, `TessDataInstaller.kt`, `TesseractOcrEngine.kt`, `SuggestionStabilizer.kt`, `PinOcrAnalyzer.kt`
- Test: `app/src/test/java/io/github/warikoda/vouchercheck/ocr/OcrDigitsTest.kt`, `TessDataInstallerTest.kt`, `SuggestionStabilizerTest.kt`

**Interfaces:**
- Consumes: `RoiMapper`, `PxRect`, `PxSize` (Task 11 — or define `PxRect`/`PxSize` here and share with `scan`).
- Produces:
  - `data class OcrLine(val text: String, val meanConfidence: Int)`
  - `object OcrDigits { fun suggestion(line: OcrLine, expectedLength: Int, minConfidence: Int = 60): String? }`
  - `class TessDataInstaller(private val openAsset: (String) -> InputStream, private val targetDir: File) { fun ensureInstalled(): File }` — verifies exact SHA-256 `7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2` (4,113,088 bytes) and throws `IllegalStateException` on mismatch while removing the temp file.
  - `interface OcrEngine : AutoCloseable { fun readDigits(bitmap: Bitmap): OcrLine }`
  - `class TesseractOcrEngine(dataPath: File) : OcrEngine` (`OEM_LSTM_ONLY`, `VAR_CHAR_WHITELIST = "0123456789"`, `PSM_SINGLE_LINE`, single analysis thread per instance).
  - `class SuggestionStabilizer(private val requiredRepeats: Int = 2) { fun offer(suggestion: String?): String?; fun reset() }`
  - `class PinOcrAnalyzer(engine, regionInView, viewSize, expectedLength, onSuggestion) : ImageAnalysis.Analyzer`

- [ ] **Step 1: Download and verify `tessdata_fast` `eng.traineddata`**

```bash
mkdir -p app/src/main/assets/tessdata
curl -sL -o app/src/main/assets/tessdata/eng.traineddata \
  https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/923915d4ced2a7235221788285785a29c4a42d4a/eng.traineddata
echo "7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2  app/src/main/assets/tessdata/eng.traineddata" | sha256sum -c
```
Expected: `OK`.

- [ ] **Step 2: Write failing tests (synthetic digits only: `4242`, `4248`, `1234567890123456`)**

```kotlin
class OcrDigitsTest {
    @Test fun exactDigitsAboveThresholdBecomeSuggestion() = assertEquals("4242", OcrDigits.suggestion(OcrLine("4242", 85), 4))
    @Test fun whitespaceIsIgnored() = assertEquals("4242", OcrDigits.suggestion(OcrLine(" 42 42\n", 85), 4))
    @Test fun wrongLengthGivesNoSuggestion() = assertNull(OcrDigits.suggestion(OcrLine("42421", 90), 4))
    @Test fun lowConfidenceGivesNoSuggestion() = assertNull(OcrDigits.suggestion(OcrLine("4242", 40), 4))
    @Test fun nonDigitsGiveNoSuggestion() = assertNull(OcrDigits.suggestion(OcrLine("42O2", 90), 4))
    @Test fun sixteenDigitOnlineId() = assertEquals("1234567890123456", OcrDigits.suggestion(OcrLine("1234 5678 9012 3456", 80), 16))
}

class SuggestionStabilizerTest {
    @Test fun sameSuggestionTwiceIsStable() { val s = SuggestionStabilizer(); assertNull(s.offer("4242")); assertEquals("4242", s.offer("4242")) }
    @Test fun nullBreaksTheRun() { val s = SuggestionStabilizer(); s.offer("4242"); s.offer(null); assertNull(s.offer("4242")) }
    @Test fun differentSuggestionRestarts() { val s = SuggestionStabilizer(); s.offer("4242"); assertNull(s.offer("4248")) }
}
```
Plus `TessDataInstallerTest` checking one-time installation of the bundled asset and checksum failure cleanup.

- [ ] **Step 3: Implement OCR classes and verify tests pass**

Run: `. scripts/env.sh && ./gradlew testDebugUnitTest --tests 'io.github.warikoda.vouchercheck.ocr.*'`
Expected: PASS.

---

### Task 11: Scanner Screen (CameraX + `zxing-cpp` + PIN OCR + 1-Tap DigitPad)

**Files:**
- Create: `app/src/main/java/io/github/warikoda/vouchercheck/scan/RoiMapper.kt`, `BarcodeCandidateFilter.kt`, `BarcodeFrameAnalyzer.kt`, `ScanOverlay.kt`, `ScannerScreen.kt`
- Create: `app/src/main/java/io/github/warikoda/vouchercheck/ui/DigitPad.kt`
- Test: `app/src/test/java/io/github/warikoda/vouchercheck/scan/RoiMapperTest.kt`, `BarcodeCandidateFilterTest.kt`

**Interfaces:**
- Consumes: `NumberFormat`, `CardNumberParser`, `CardNumber`, `CardCapture`, `DigitEntryState` (Tasks 2, 6), `ProviderProfile`, `RelRect` (Task 3), `OcrEngine`, `TessDataInstaller`, `PinOcrAnalyzer` (Task 10).
- Produces:
  - `data class PxSize(val width: Int, val height: Int)`, `data class PxRect(val left: Int, val top: Int, val right: Int, val bottom: Int)`
  - `object RoiMapper`: `CARD_ASPECT = 85.60f / 53.98f`, `cardFrameInView(view)`, `regionInView(card, region)`, `viewToUprightImage(viewRect, view, uprightImage)` (`PreviewView.ScaleType.FILL_CENTER` inverse transform, clamped to image bounds).
  - `class BarcodeCandidateFilter(format, requiredRepeats = 2)`
  - `class BarcodeFrameAnalyzer(reader, filter, onStable) : ImageAnalysis.Analyzer`
  - `@Composable fun ScannerScreen(profile: ProviderProfile, autoReadPinOcr: Boolean, onCaptured: (CardCapture) -> Unit, onBack: () -> Unit)`
  - `@Composable fun DigitPad(state: DigitEntryState, onChange: (DigitEntryState) -> Unit, onConfirm: (String) -> Unit)`

- [ ] **Step 1: Write failing tests for `RoiMapper` and `BarcodeCandidateFilter`**

Test `cardFrameInView` (portrait and landscape), `regionInView`, `viewToUprightImage` (`FILL_CENTER` cropping and clamping), `stableAfterTwoMatchingFrames` (both Lidl AI `90` 18-digit and AI `91` 20-digit), `foreignEanIsIgnored`, `foreignQrCodeIsIgnored`, `changingCandidateResetsStability`, `firstAcceptedReadInFrameWins`, and `resetForgetsCandidate`.

- [ ] **Step 2: Implement `RoiMapper`, `BarcodeCandidateFilter`, `BarcodeFrameAnalyzer`, `ScanOverlay`, `DigitPad`, and `ScannerScreen`**

`ScannerScreen` flow:
1. Request `CAMERA` permission; without permission, show manual card number entry immediately.
2. Bind CameraX `Preview` + `ImageAnalysis` (`STRATEGY_KEEP_ONLY_LATEST`, single-thread executor).
3. Start with `BarcodeFrameAnalyzer` (`BarcodeReader.Options(formats = setOf(BarcodeReader.Format.ALL_READABLE), tryHarder = true, tryRotate = true)`).
4. On stable barcode: play `HapticFeedbackConstants.CONFIRM`. If `profile.card.confirmScannedNumber`, show editable confirmation field.
5. If `profile.card.requiresPin`: show `DigitPad` immediately (minimum 64 dp digit buttons, 1-tap box selection). When `autoReadPinOcr` is `true`, initialize `TessDataInstaller` on `Dispatchers.IO` and switch `ImageAnalysis` to `PinOcrAnalyzer` for `pinRegion` (or `numberTextRegion` first for Müller's 16-digit Online-ID). A stable OCR suggestion populates `DigitEntryState.fromSuggestion` only if the user has not typed yet; tapping any box corrects a single digit; OK confirms and calls `onCaptured(CardCapture(number, pin))`. If `autoReadPinOcr` is `false` or OCR init fails, stop analysis and keep manual `DigitPad`.

- [ ] **Step 3: Build and verify tests pass**

Run: `. scripts/env.sh && ./gradlew testDebugUnitTest assembleDebug`
Expected: `BUILD SUCCESSFUL`.

---

### Task 12: Home, Result, Settings Screens, and `MainActivity` Wiring

**Files:**
- Create: `app/src/main/java/io/github/warikoda/vouchercheck/ui/ProviderListScreen.kt`, `ResultScreen.kt`, `SettingsScreen.kt`, `Theme.kt`
- Modify: `app/src/main/java/io/github/warikoda/vouchercheck/MainActivity.kt`, `app/src/main/res/values/strings.xml`, `app/src/main/res/values-de/strings.xml`
- Test: `app/src/test/java/io/github/warikoda/vouchercheck/ui/ResultFormattingTest.kt`

**Interfaces:**
- Consumes: Tasks 3–11 (`CheckFlowViewModel`, `CheckFlow`, `Screen`, `AppSettings`, `WebViewHolder`, `SecureWindowPolicy`, `SecureWindow`, `ScannerScreen`, `CheckScreen`).
- Produces:
  - `fun tallyLine(tally: SessionTally, cardSingular: String, cardPlural: String, unreadableSuffix: (Int) -> String): String`
  - `@Composable fun ProviderListScreen(activeProfiles: List<ProviderProfile>, tally: SessionTally, onChoose: (String) -> Unit, onOpenSettings: () -> Unit, onEndSession: () -> Unit)`
  - `@Composable fun ResultScreen(profile: ProviderProfile, result: BalanceResult, tally: SessionTally, onScanNext: () -> Unit, onSwitchProvider: () -> Unit)`
  - `@Composable fun SettingsScreen(settings: AppSettings, onThemeChange: (ThemeMode) -> Unit, onLanguageChange: (AppLanguage) -> Unit, onToggleProvider: (String, Boolean) -> Unit, onScreenProtectionChange: (Boolean) -> Unit, onAutoReadPinOcrChange: (Boolean) -> Unit, onClearWebViewData: () -> Unit, onBack: () -> Unit)`

- [ ] **Step 1: Write failing formatting tests and implement**

Verify exact UX contract across all five screens:
- **Screen 1 (`ProviderListScreen` / Home)**:
  - Top bar: vector logo (`ic_vouchercheck_logo`), title `VoucherCheck`, and Settings gear icon button ONLY. No `+ Add` button, no custom URL dialog, no technical storage subtitle, and no affiliation disclaimer.
  - Enabled built-in providers listed as large cards (`displayName` + `PIN required` / `No PIN`). Empty state links directly to Settings if all 9 are toggled off.
  - Bottom session tally bar (`<N> cards · <total>` + `End session`) rendered **ONLY when `tally.cardCount > 0`**.
- **Screen 4 (`ResultScreen`)**:
  - **`FLAG_SECURE` is OFF** (enforced by `SecureWindowPolicy`).
  - Large balance (`MaterialTheme.typography.displayLarge`, `fontFeatureSettings = "tnum"`), semantic status pill (`ACTIVE` green, `EXPIRED` red, `INACTIVE` gray, `OTHER` neutral with verbatim status string), expiry date (if present), masked card number (`•••• <last4>`), session tally, `Scan next` (keeps session cookies & DOM storage warm), `Switch provider`.
- **Screen 5 (`SettingsScreen`)**:
  - Theme selector: `Auto` / `Light` / `Dark`.
  - Language selector: `Auto` / `EN` / `DE` (persisted in DataStore; applied via locale-aware `attachBaseContext` / configuration wrapper and activity recreate from Settings).
  - Active providers: 9 switches for the 9 built-in providers.
  - `Screen protection (FLAG_SECURE)` switch (default ON, helper text stating Scanner and Check screens only).
  - `Auto-read PIN via OCR` switch (default ON).
  - `WebView data` row with `Clear now` button triggering `webViewHolder.clearAllWebViewData()` and confirmation Snackbar.
  - About / Licenses section showing version `1.0.0`, `GPL-3.0-or-later`, GitHub repository `WariKoda/VoucherCheck`, third-party notices, and verbatim disclaimer: `"Not affiliated with any listed retailer. No card numbers or PINs are stored on this device."`.
- **`MainActivity`**:
  - On fresh process startup (`onCreate`), initializes `WebViewHolder(this)` and calls `webViewHolder.clearAllWebViewData()` once before any provider loads, guaranteeing no leftover cookies or DOM storage survive process death.
  - Applies `SecureWindow(enabled = SecureWindowPolicy.shouldProtect(flowState.screen, appSettings.screenProtectionEnabled))`.
  - `End session` invokes `flow.endSession()` and `webViewHolder.clearAllWebViewData()`.
  - `Switch provider` invokes `flow.switchProvider()` and `webViewHolder.releaseController()`.
  - `onDestroy` calls `webViewHolder.webView.destroy()`.

- [ ] **Step 2: Build and smoke-test on emulator**

Run: `. scripts/env.sh && ./gradlew testDebugUnitTest assembleDebug && $ANDROID_HOME/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk`
Expected: `BUILD SUCCESSFUL`, `Success`. Home shows 9 providers with no tally bar at 0 cards; Settings toggles theme, language, providers, `FLAG_SECURE`, OCR, and `Clear now`.

---

### Task 13: Release Hardening, 16 KB Page Alignment, Reproducibility, and F-Droid Lint

**Files:**
- Modify: `app/proguard-rules.pro`
- Create: `scripts/check-reproducible.sh`, `scripts/fdroid-lint.sh`

**Interfaces:**
- Consumes: complete v1.0.0 app from Tasks 1–12.
- Produces: unsigned reproducible release APK `app/build/outputs/apk/release/app-release-unsigned.apk` (via `-PunsignedRelease`) and signed local release APK (when `key.properties` is present per `docs/signing.md`).

- [ ] **Step 1: Add R8 rules in `app/proguard-rules.pro`**

Strip all `android.util.Log` calls via `-assumenosideeffects` and keep `@Serializable` classes in `io.github.warikoda.vouchercheck.web` and `io.github.warikoda.vouchercheck.provider`.

- [ ] **Step 2: Build unsigned release APK and check zero `Log` calls + 16 KB alignment**

```bash
. scripts/env.sh && ./gradlew assembleRelease -PunsignedRelease \
 && D=$(mktemp -d) && unzip -q -o app/build/outputs/apk/release/app-release-unsigned.apk 'classes*.dex' -d $D \
 && for f in $D/classes*.dex; do $ANDROID_HOME/build-tools/36.1.0/dexdump -d $f; done \
  | grep -cE 'invoke-static .*Landroid/util/Log;\.(v|d|i|w|e|wtf):'
. scripts/env.sh && $ANDROID_HOME/build-tools/36.1.0/zipalign -c -P 16 -v 4 app/build/outputs/apk/release/app-release-unsigned.apk > /dev/null; echo "exit=$?"
```
Expected: `BUILD SUCCESSFUL`, log invocation count `0`, `zipalign` `exit=0` (verifying both `zxing-cpp` and `Tesseract4Android` native libraries).

- [ ] **Step 3: Check reproducible builds and F-Droid lint**

- `scripts/check-reproducible.sh`: runs `./gradlew clean assembleRelease -PunsignedRelease --no-build-cache --no-configuration-cache` twice and verifies identical SHA-256 checksums.
- `scripts/fdroid-lint.sh`: copies `fdroid/io.github.warikoda.vouchercheck.yml` into a temp fdroiddata layout and runs `pipx run --spec fdroidserver==2.4.6 fdroid lint io.github.warikoda.vouchercheck`.

Run:
```bash
. scripts/env.sh && bash scripts/check-reproducible.sh
bash scripts/fdroid-lint.sh
```
Expected: identical checksums (`exit 0`) and zero lint errors.

---

### Task 14: Device Verification and v1.0.0 Release Prep

**Files:**
- Modify: `app/src/main/java/io/github/warikoda/vouchercheck/provider/ProviderCatalog.kt`, `app/src/test/java/io/github/warikoda/vouchercheck/provider/ProviderCatalogTest.kt`
- Modify: `docs/providers-research.md` (record dated device verification results)

- [ ] **Step 1: Run the device verification checklist from `docs/providers-research.md`**

Use `chrome://inspect` on the debug build against physical cards (keeping all real card numbers, PINs, and photos strictly outside the repo):
- Verify Lidl 18-digit (AI `90`) and 20-digit (AI `91`) barcode scans, PIN OCR suggestion + 1-tap correction, Vue `v-model` fill, and result extraction.
- Verify EDEKA (`evci`) and Budni (`bvci`) 32-digit GS1-128 scans, `#cardNumber1`/`#cardNumber2`/`#pin` binding, untouched `captchaInput`/`captchaInput2`, and `/saldo` result extraction.
- Verify ALDI Gift Card (`aldi`), dm (`dm`), Woolworth, ALDI Nord Shopping Voucher, Action, and Müller; promote verified profiles to `VERIFIED_DOM` and refine `ScanLayoutSpec` coordinates.

- [ ] **Step 2: Verify privacy, `FLAG_SECURE`, rotation, and session cleanup on device**

- Confirm screenshots are blocked on Screen 2 (`Scanner`) and Screen 3 (`Check`) when `Screen protection` is ON, and **allowed on Screen 4 (`Result`)**.
- Confirm rotating on Screen 3 preserves the loaded page and inputs.
- Confirm `Scan next` keeps cookie banners dismissed, while `End session`, Settings `Clear now`, and `adb shell am kill io.github.warikoda.vouchercheck` followed by relaunch wipe cookies and `localStorage` completely.

- [ ] **Step 3: Re-run full verification suite**

Run:
```bash
. scripts/env.sh && ./gradlew testDebugUnitTest connectedDebugAndroidTest
. scripts/env.sh && bash scripts/check-reproducible.sh
bash scripts/fdroid-lint.sh
```
Expected: all unit tests, instrumentation tests, reproducibility check, and F-Droid lint pass. Tag `v1.0.0` only after merging to `main`.
