# VoucherCheck: Design

Last updated: 2026-12-13. Provider facts and sources: `docs/providers-research.md`. Implementation plan: `docs/implementation-plan.md`. Signing setup: `docs/signing.md`.

## Purpose

Checking a stack of gift cards from the same retailer today means repeating the same routine for every card: open the retailer page, dismiss the cookie banner, type 18 to 27 digits and a scratched-off PIN, solve a CAPTCHA, note the balance, and reload. VoucherCheck shortens that loop to: hold the card in front of the camera, confirm the PIN, solve the CAPTCHA on the real retailer page, read the balance, and tap `Scan next`.

The app does not replace the retailer's website. It loads the page visibly in a WebView, fills the scanned fields, and reads the result from the page. Solving the CAPTCHA and submitting the form always remain with the user.

Target users are private individuals and small organizations in Germany. Distribution runs via GitHub Releases and the official F-Droid repository (`WariKoda/VoucherCheck`).

## Goals

- Batch checking: one tap (`Scan next`) returns to the scanner while keeping the WebView, session cookies, and DOM storage warm so cookie banners stay dismissed across cards in the same session.
- Unified v1.0.0 capture: barcode scanning via `zxing-cpp` (`io.github.zxing-cpp:android:3.2.2`) and on-device PIN OCR via `Tesseract4Android` (`cz.adaptech.tesseract4android:tesseract4android-openmp:4.9.0` + `tessdata_fast` `eng.traineddata`), paired with a large 1-tap correction digit pad.
- Readable results: large tabular-numeral balance, semantic status pill, expiry date, masked card ending (`•••• <last4>`), and in-memory session tally.
- Nine built-in provider profiles covering eight retailer platforms (`docs/providers-research.md`), each individually toggleable in Settings.
- Free software (`GPL-3.0-or-later`), reproducible unsigned release builds (`-PunsignedRelease`), compliant with the F-Droid Inclusion Policy.

## Non-Goals

- No balance history, no export, and no card wallet or vault.
- No headless balance checks and no direct HTTP client talking to retailer APIs.
- No support for cards requiring account login or in-store-only checks (Kaufland, Penny, Netto, Norma, KiK, TEDi, Rossmann; see `docs/providers-research.md`).
- No iOS or desktop build.
- No remote catalog auto-updater; selector updates ship with app releases.
- No custom provider URLs in v1.0.0 (deferred to **Future Ideas / Roadmap**).

## Anti-Goals

VoucherCheck refuses to build these behaviors even where they are technically trivial:

- **No CAPTCHA solving, waiting out, or bypassing.** This covers image, text, and proof-of-work challenges, including EDEKA/Budni's client-side text CAPTCHA (`captchaInput`) and honeypot (`captchaInput2`). The app never preloads a retailer page in the background to let a proof-of-work challenge finish before the user opens the page.
- **No automatic form submission.** The bridge script never clicks a button, never calls `submit()` or `requestSubmit()`, and never invokes retailer APIs directly. This applies even to CAPTCHA-free forms such as Woolworth.
- **No identity spoofing or WAF bypass.** The WebView sends its standard User-Agent and does not attempt to evade bot protection.
- **No persistent storage of card numbers or PINs**, not even temporarily or encrypted.
- **No retailer logos or brand color schemes.** Retailers appear by name only, and the Settings About section states non-affiliation plainly.

## Hard Constraints

1. **F-Droid Inclusion Policy** (<https://f-droid.org/docs/Inclusion_Policy/>, reviewed 2026-12-13):
   - All dependencies use free licenses. Prebuilt binaries come only from trusted Maven repositories listed by the policy (Maven Central, Google Maven, JitPack.io).
   - No Google Play Services, Firebase, Crashlytics, or `com.google.mlkit:*`.
   - Native added functionality beyond the embedded web page: camera barcode scanner, on-device PIN OCR, form prefill, and in-memory session tally.
   - No trademarked retailer logos.
2. **Reproducible Builds** (<https://f-droid.org/docs/Reproducible_Builds/>):
   - Disable `ArtProfile` tasks (`baseline.prof`/`baseline.profm` are non-deterministic).
   - Strip `dependenciesInfo` from APK and Bundle (`includeInApk = false`, `includeInBundle = false`).
   - Disable PNG crunching (`isCrunchPngs = false`) and use vector drawables for the app icon and UI graphics.
   - Support `-PunsignedRelease` for clean unsigned release APKs from a release tag (see `docs/signing.md`).
3. **Zero persistence of card data**: never written to DataStore, SharedPreferences, databases, files, logs, crash dumps, clipboard beyond Screen 3, WebView form data, or Android Autofill. Only user preferences (theme, language, enabled built-in provider IDs, screen protection toggle, OCR toggle) persist in DataStore.
4. **No CAPTCHA bypass and no programmatic form submission** (see Anti-Goals).
5. **Local build toolchain**: `ANDROID_HOME=/home/bdgraue/Android/Sdk`, Gradle exclusively via `./gradlew`, `JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64` (never the system default JDK 25, and no Gradle toolchain auto-provisioning).

## Compared Approaches

- **Approach A (chosen)**: Native Android with Kotlin, Jetpack Compose, CameraX, `zxing-cpp` for barcodes, and `Tesseract4Android` for on-device PIN OCR, both shipped in v1.0.0. Both libraries are Apache-2.0 and hosted on F-Droid-approved repositories (Maven Central and JitPack via `exclusiveContent`). CameraX `ImageProxy` feeds directly into `zxingcpp.BarcodeReader.read(ImageProxy)`, and Tesseract runs on a cropped PIN region with digit whitelist `0123456789` while keeping the manual digit pad immediately usable as fallback or when OCR is turned off in Settings.
- **Approach B (rejected)**: Native Android without embedded OCR, relying solely on manual PIN entry or an external OCR intent. Saves ~18 MB APK size (4 MB traineddata + native libs across ABIs), but forces manual typing or app switching on every card. Users who prefer manual entry can turn off `Auto-read PIN via OCR` in Settings.
- **Approach C (rejected)**: Flutter. No local Flutter SDK, extra SDK setup in the F-Droid recipe, and native Android bindings for `zxing-cpp`, Tesseract, and the WebView bridge would still be required.
- **PWA (excluded upfront)**: CORS, `X-Frame-Options`, and Incapsula block cross-origin fetches and iframe embedding.

## Architecture

Single Gradle module `:app`, package and `applicationId` `io.github.warikoda.vouchercheck`. Domain logic (provider catalog, card-number parsing, amount parsing, flow state machine, bridge protocol, ROI math, OCR digit filtering) is pure Kotlin with no Android framework dependencies and runs under JVM unit tests. The Android layer (CameraX, Tesseract wrapper, WebView bridge, DataStore, Compose UI) stays thin.

### Provider Profiles

Each retailer is a declarative `ProviderProfile` in `ProviderCatalog`. Adding a retailer adds a data record rather than branching code.

- **`CardSpec`**: `NumberFormat`, `pinLength` (`null` means no PIN), and `confirmScannedNumber` (`true` when the scanned value must be confirmed by the user before checking: Action, Woolworth, ALDI Nord Shopping Voucher, Müller).
- **`NumberFormat`** (four sealed variants):
  - `Gs1OrPlain(aiSerialLengths, acceptAny18DigitPrefixForLength)`: accepts printed digits of any length in `aiSerialLengths.values`, HRI parenthesized GS1-128 `(01)<14-digit GTIN>(<AI>)<serial>`, and plain GS1-128 `01<14-digit GTIN><AI><serial>` (with optional `\u001D` group separator).
    - **Lidl**: supports both card generations: AI `90` + 18 digits and AI `91` + 20 digits, plus raw 18- or 20-digit barcodes (`aiSerialLengths = mapOf("90" to 18, "91" to 20)`).
    - **ALDI Süd & ALDI Nord (Gift Card)**: accepts raw 20 digits, GS1-128 AI `90`/`91` + 20 digits, and 38-digit epay barcodes with an 18-digit prefix + 20-digit card number (`aiSerialLengths = mapOf("90" to 20, "91" to 20)`, `acceptAny18DigitPrefixForLength = 20`).
  - `FixedPrefixSplit(prefix, partLengths, gs1GtinPrefix, gs1SerialAi = "21")`: accepts 32-digit GS1-128 barcodes (`01` + `gs1GtinPrefix` + `part1` + `gs1SerialAi` + `part2`, with or without HRI parentheses or `\u001D`), 27-digit printed numbers (`prefix` + `part1` + `part2`), and prefixless `part1` + `part2`.
    - **EDEKA (`evci`)**: `prefix = "4041578"`, `partLengths = [6, 14]`, `gs1GtinPrefix = "04041578"`, `gs1SerialAi = "21"` (32-digit GS1-128 `0104041578<6>21<14>`).
    - **Budni (`bvci`)**: `prefix = "40415781"`, `partLengths = [5, 14]`, `gs1GtinPrefix = "040415781"`, `gs1SerialAi = "21"` (32-digit GS1-128 `01040415781<5>21<14>`).
  - `Digits(lengths)`: dm `{8, 24}`, Müller `{16}`.
  - `FreeText(minLength, maxLength)`: Action, Woolworth, ALDI Nord Shopping Voucher. Strips whitespace only; user confirms the scanned value.
- **`ScanLayoutSpec`**: relative card coordinates (`0f..1f`) for `barcodeRegion`, `pinRegion`, `pinHint` (`ABOVE_BARCODE_RIGHT` for Lidl and ALDI, `BELOW_BARCODE` for EDEKA, `FREE_CROP` draggable box for dm and Müller, `NONE` for PIN-less cards), and optional `numberTextRegion` (Müller 16-digit Online-ID OCR).
- **`WebFormSpec`**: CSS selectors for `numberFields` (one per number part), `pinField`, `ResultSelectors` (container, balance, optional status, optional expiry, optional labeled table-row lookup for ALDI `#response tr`), and error selectors (`VALIDATION`, `CONNECTION`, `CAPTCHA`). `null` means copy-bar-only.
- **`VerificationState`**:
  - `VERIFIED_DOM`: selectors confirmed on a physical device.
  - `SELECTORS_UNVERIFIED`: starting selectors from HTML/bundle inspection or `milangress/outis` (Lidl, EDEKA, Budni, Woolworth, ALDI Gift Card, dm); copy bar stays visible alongside auto-fill until device verification completes.
  - `COPY_BAR_ONLY`: no DOM selectors yet (ALDI Nord Shopping Voucher, Action, Müller).
- **`allowedOriginRules`**: origins permitted to receive `bridge.js` and send bridge messages (e.g. `https://www.lidl.de`, `https://evci.pin-host.com`; ALDI includes both `https://www.helaba.com` and `https://aldi-balance.epayworldwide.com`).
- **`navigationHosts`**: main-frame hosts allowed inside the WebView without prompting; defaults to hosts in `allowedOriginRules`.

### Scanner (Screen 2)

CameraX binds `Preview` to a `PreviewView` (hosted via `AndroidView`) and `ImageAnalysis` with `STRATEGY_KEEP_ONLY_LATEST`. An overlay draws an ID-1 card frame (`85.60 × 53.98 mm`) and the provider's `barcodeRegion` and `pinRegion` with a positional hint.

1. **Barcode phase**: `zxing-cpp` reads each full analysis frame (`BarcodeReader.read(imageProxy)`). `BarcodeCandidateFilter` picks the first decoded barcode accepted by `CardNumberParser` for the active provider. Printed non-barcode numbers such as Lidl's 18-digit `Seriennr.` are never decoded by `zxing-cpp`. Seeing the same parsed `CardNumber` in two consecutive frames triggers confirmation haptics (`HapticFeedbackConstants.CONFIRM`).
2. **PIN phase (when `card.requiresPin`)**: the large 1-tap correction `DigitPad` appears immediately so the user never has to wait for OCR.
   - When `Auto-read PIN via OCR` is enabled in Settings (default ON), `ImageAnalysis` switches to `PinOcrAnalyzer`. It rotates the frame upright, crops `pinRegion` (or `numberTextRegion` first for Müller's 16-digit Online-ID), and runs `TesseractOcrEngine` with `VAR_CHAR_WHITELIST = "0123456789"` and `PSM_SINGLE_LINE`. Only a suggestion with exact length (`pinLength`) and confidence `>= 60` repeated across two consecutive frames populates `DigitEntryState.fromSuggestion`. Users fix any misread digit with one tap on its box, and confirm explicitly with OK; an OCR proposal is never submitted without confirmation.
   - When `Auto-read PIN via OCR` is disabled in Settings, or if Tesseract initialization fails, the scanner skips OCR and uses the `DigitPad` directly.
3. **No camera permission**: falls back cleanly to manual number entry via `DigitPad` (or text field for `FreeText`) without blocking the flow.

### Check Page (Screen 3): WebView and Bridge

One `WebView` instance per `MainActivity`, owned by `WebViewHolder` and kept alive across screen transitions. `MainActivity` handles rotation and configuration changes (`android:configChanges`) so the WebView is not recreated on rotation.

WebView settings: JavaScript enabled, DOM storage enabled, `setAllowFileAccess(false)`, `setSupportMultipleWindows(false)`, `setSaveFormData(false)`, `mediaPlaybackRequiresUserGesture = true`, `importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS`. Third-party cookies are enabled only for profiles that require cross-origin iframes (`aldi`). Main-frame navigations outside `navigationHosts` ask before opening in an external browser; subframes (such as reCAPTCHA or Friendly Captcha iframes) remain untouched.

Bridge via `androidx.webkit`:

- `WebViewCompat.addWebMessageListener(webView, "VoucherCheckBridge", allowedOriginRules, listener)` exposes `window.VoucherCheckBridge` only inside allowed origins.
- `WebViewCompat.addDocumentStartJavaScript(webView, script, allowedOriginRules)` injects `bridge.js` with serialized provider selectors into the same origins.
- Because `addDocumentStartJavaScript` takes effect on the next loaded document, `CheckWebViewController` lives for the duration of a provider session rather than a single card. Subsequent cards (`Scan next`) reuse the existing page and `replyProxy` without reloading.
- If either `WebViewFeature.WEB_MESSAGE_LISTENER` or `WebViewFeature.DOCUMENT_START_SCRIPT` is missing, Screen 3 falls back to copy-bar-only mode and explains why.

Message protocol (JSON strings, discriminator `"type"`):

1. Page -> App `{"type":"ready"}`: all configured `numberFields` (and `pinField`, if required) are present (waits up to 15 s via `MutationObserver`).
2. App -> Page via `replyProxy.postMessage`: `{"type":"fill","parts":[...],"pin":"1234","collectOnLoad":false}`. Card data goes only to the frame that reported `ready` inside an allowed origin.
3. Page: writes values via the native `HTMLInputElement.prototype.value` setter, dispatches bubbling `input` and `change` events, scrolls the first field into view, resets `armed = false`, and sends `{"type":"filled","fieldCount":N}`.
4. Page attaches passive capture-phase `click` and `submit` listeners that only set `armed = true`. The `MutationObserver` on the result container emits `{"type":"result","balance":"...","status":"...","expires":"...","trigger":"mutation"}` or `{"type":"error","kind":"validation|connection|captcha","text":"..."}` only while `armed` is true. This prevents re-reporting a previous card's result that is still rendered on the page after `Scan next`.
5. If submitting triggers a full page reload (e.g. Woolworth's POST form), the new document sends `ready` again. Because the controller knows the current card was already filled, it sends `collectOnLoad: true`; if a visible result is present on load, `bridge.js` sends `result` with `"trigger":"load"`.
6. Tapping `Read result` on Screen 3 sends `{"type":"readResult"}`. The script replies with `result` (`"trigger":"manual"`) or `{"type":"noResult"}`, covering back-to-back cards with identical balances where the page DOM does not mutate.
7. If a required input selector is missing after `waitTimeoutMs`, `bridge.js` sends `{"type":"selectorMissing","selector":"..."}` and Screen 3 shows the copy bar with an explanation.

`bridge.js` never clicks elements, never submits forms, never references or touches any CAPTCHA or honeypot element, and never calls `console.*`.

Copy bar: sits above the WebView with one large tap-to-copy button per number part and for the PIN. Copying sets `ClipDescription.EXTRA_IS_SENSITIVE` (API 33+) to hide previews. Leaving Screen 3 calls `SensitiveClipboard.clearIfOwned()` to wipe the clipboard if VoucherCheck wrote the current entry. For `COPY_BAR_ONLY` providers, Screen 3 provides an `Enter balance manually` dialog so Screen 4 and the session tally still work.

### Result (Screen 4) and Session Tally

German euro strings (`25,00 €`, `€ 25,00`, `25,00 EUR`, `1.234,56 €`, with normal or non-breaking spaces) parse into integer cents (`EuroAmount`). Any non-matching string stays visible verbatim as `Unreadable(raw)` and is excluded from the sum. `SessionTally` counts unreadable cards separately (e.g. `3 cards · 75,00 € · 1 unreadable`).

Status mapping: `Aktiv` -> `ACTIVE` (green), `Inaktiv` -> `INACTIVE` (neutral/gray), `Abgelaufen` -> `EXPIRED` (red). Any other text — such as Lidl's `Ready, not redeemed` — renders verbatim in a neutral pill so the app never misclassifies an unknown retailer status.

`SessionTally` lives solely in `CheckFlowViewModel` memory and disappears on process death or `End session`.

### Flow State Machine

`CheckFlow` is a pure Kotlin state machine with five screens:

- `Screen.ProviderList` (Home)
- `Screen.Scanner(providerId)`
- `Screen.Check(providerId, capture)`
- `Screen.Result(providerId, result)`
- `Screen.Settings`

`CardCapture` exists only inside `Screen.Check`. Transitioning to `Screen.Result` retains only `maskedNumber` (`•••• <last4>`). Navigating back from `Check` discards `CardCapture`. `CardNumber.toString()`, `CardCapture.toString()`, `DigitEntryState.toString()`, and `AppCommand.Fill.toString()` emit masked placeholders so accidental logging or exception formatting cannot leak digits.

### Persistence (DataStore)

DataStore Preferences (`app_settings.preferences_pb`) stores only non-sensitive user preferences (`AppSettings`):

- `theme_mode`: `AUTO`, `LIGHT`, `DARK` (default `AUTO`).
- `app_language`: `AUTO`, `EN`, `DE` (default `AUTO`).
- `active_provider_ids`: `Set<String>` (defaults to all 9 built-in provider IDs when unset on first launch; unknown IDs are filtered out safely).
- `screen_protection_enabled`: `Boolean` (default `true`).
- `auto_read_pin_ocr`: `Boolean` (default `true`).

`android:allowBackup="false"` prevents Android Auto Backup from copying the WebView directory or cookies.

### Privacy, `FLAG_SECURE`, and Session Cleanup

- **In-memory only**: card numbers and PINs exist only in RAM during `Screen.Check`.
- **Window protection (`FLAG_SECURE`)**: controlled by Settings `Screen protection (FLAG_SECURE)` (default ON). Applied strictly on **Screen 2 (`Scanner`)** and **Screen 3 (`Check`)**. **`FLAG_SECURE` is OFF on Screen 4 (`Result`)** so users can screenshot their verified balance (which shows only `•••• <last4>`, never the full card number or PIN), and OFF on `ProviderList` and `Settings`.
- **No logging in release**: R8 strips all `android.util.Log.*` calls via `-assumenosideeffects`; no crash reporter is bundled.
- **Session lifecycle and complete WebView wipe**:
  - Within an active session (`Scan next`), cookies and DOM storage stay warm so cookie banners stay dismissed across consecutive cards.
  - WebView data is wiped completely — `CookieManager.getInstance().removeAllCookies(null)` + `flush()`, `WebStorage.getInstance().deleteAllData()`, `webView.clearCache(true)`, `webView.clearFormData()`, and `webView.clearHistory()` — on three triggers:
    1. Tapping `End session` in the Home session tally bar.
    2. Tapping `Clear now` under `WebView data` in Settings.
    3. Fresh app startup after process death (before loading any provider page).

## UX: Five Screens

1. **Screen 1 — `ProviderListScreen` (Home)**:
   - Top bar displays the vector app logo, the title `VoucherCheck`, and a Settings gear button only. No `+ Add` button, no technical storage subtitle, and no affiliation disclaimer on this screen.
   - List of enabled built-in providers (large cards showing retailer name and `PIN required` / `No PIN`). If the user disables all 9 providers in Settings, an empty-state message directs them to Settings.
   - Bottom session tally bar (`<N> cards · <total>` + `End session`) renders **only when `tally.cardCount > 0`** and stays hidden at 0 cards.
2. **Screen 2 — `ScannerScreen`** (`FLAG_SECURE` when enabled):
   - Top bar with provider name and `Enter manually` action.
   - CameraX preview with ID-1 card frame, barcode band, and PIN region hint (draggable for `FREE_CROP` providers).
   - After barcode lock: 1-tap correction `DigitPad` (pre-populated with OCR suggestion when `Auto-read PIN via OCR` is ON and Tesseract reaches two stable frames).
3. **Screen 3 — `CheckScreen`** (`FLAG_SECURE` when enabled):
   - Top bar with provider name and masked card ending (`•••• <last4>`).
   - Banner reminding the user to solve the CAPTCHA and submit on the page.
   - Copy bar (when `showCopyBar` is true) with sensitive clipboard buttons, plus `Read result` (or `Enter balance manually` for `COPY_BAR_ONLY` providers).
   - Visible WebView below.
4. **Screen 4 — `ResultScreen`** (**`FLAG_SECURE` OFF**):
   - Large balance rendered with `MaterialTheme.typography.displayLarge` and `fontFeatureSettings = "tnum"` (or raw text + unreadable label when parsing fails).
   - Semantic status pill (`ACTIVE` green, `EXPIRED` red, `INACTIVE` gray, unknown statuses shown verbatim in neutral styling).
   - Expiry date (if returned), masked card number (`•••• <last4>`), and current session tally.
   - Two primary buttons: `Scan next` (keeps WebView cookies and DOM storage warm) and `Switch provider`.
5. **Screen 5 — `SettingsScreen`**:
   - **Theme**: segmented choice `Auto` / `Light` / `Dark`.
   - **Language**: segmented choice `Auto` / `EN` / `DE`.
   - **Active providers**: 9 switches toggling the built-in retailers shown on Home.
   - **Screen protection (`FLAG_SECURE`)**: switch (default ON; applies to Scanner and Check screens only).
   - **Auto-read PIN via OCR**: switch (default ON).
   - **WebView data**: `Clear now` action button (wipes cookies, DOM storage, cache, form data, and history immediately).
   - **About / Licenses**: app version, `GPL-3.0-or-later`, repository link (`WariKoda/VoucherCheck`), third-party license notices (`zxing-cpp`, `Tesseract4Android`, `tessdata_fast`), and the verbatim notice: `"Not affiliated with any listed retailer. No card numbers or PINs are stored on this device."`.

UI strings ship in English (`res/values/strings.xml`) and German (`res/values-de/strings.xml`), selectable via Settings (`Auto` follows the system locale).

## Dependencies

Verified on 2026-12-13 against Maven Central, Google Maven, JitPack, Gradle Plugin Portal, and upstream repositories.

| Component | Version | License | Source | Notes |
|---|---|---|---|---|
| Android Gradle Plugin | 9.4.1 | Apache-2.0 | Google Maven | Highest AGP version fully supported by Kotlin 2.5.0 |
| Gradle | 9.8.1 | Apache-2.0 | services.gradle.org | SHA-256 pinned in wrapper properties |
| Kotlin (Compose & Serialization plugins) | 2.5.0 | Apache-2.0 | Gradle Plugin Portal | Uses AGP 9 built-in Kotlin |
| Compose BOM | 2026.12.00 | Apache-2.0 | Google Maven | `ui` 1.13.1, `material3` 1.5.0; requires `compileSdk` 37.1 |
| `activity-compose` | 1.13.0 | Apache-2.0 | Google Maven | |
| `lifecycle-runtime-compose`, `lifecycle-viewmodel-compose` | 2.11.1 | Apache-2.0 | Google Maven | |
| `core-ktx` | 1.19.1 | Apache-2.0 | Google Maven | Requires `compileSdk` 37 |
| CameraX (`core`, `camera2`, `lifecycle`, `view`) | 1.7.0 | Apache-2.0 | Google Maven | |
| `androidx.webkit` | 1.18.0 | Apache-2.0 | Google Maven | `addWebMessageListener`, `addDocumentStartJavaScript` |
| `datastore-preferences` | 1.3.0 | Apache-2.0 | Google Maven | |
| `kotlinx-serialization-json` | 1.13.0 | Apache-2.0 | Maven Central | Bridge protocol serialization |
| `kotlinx-coroutines-test` | 1.11.0 | Apache-2.0 | Maven Central | Unit tests only |
| `io.github.zxing-cpp:android` | 3.2.2 | Apache-2.0 | Maven Central | Built with `ANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON` |
| `cz.adaptech.tesseract4android:tesseract4android-openmp` | 4.9.0 | Apache-2.0 | JitPack (`exclusiveContent`) | Tesseract 5.5.1 + Leptonica 1.85.0 |
| `tessdata_fast` `eng.traineddata` | Commit `923915d4` | Apache-2.0 | GitHub `tesseract-ocr/tessdata_fast` | 4,113,088 bytes, SHA-256 `7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2` |
| JUnit | 4.13.2 | EPL-1.0 | Maven Central | Unit tests only |
| `androidx.test` `ext-junit` / `runner` | 1.3.0 / 1.7.0 | Apache-2.0 | Google Maven | Instrumentation tests only |

SDK targets: `compileSdk = 37`, `compileSdkMinor = 1` (`platforms;android-37.1`), `targetSdk = 37`, `minSdk = 26` (Autofill APIs available without version guards), Java/Kotlin target 17. No navigation library is needed for a 5-screen pure Kotlin state machine.

## License and F-Droid Packaging

- **License**: `GPL-3.0-or-later`. Copyleft keeps forks with modified provider catalogs open; all runtime dependencies use Apache-2.0, which the FSF lists as compatible with GPLv3 (<https://www.gnu.org/licenses/license-list.html#apache2>). A `NOTICE` file attributes `zxing-cpp`, Tesseract, Leptonica, libjpeg, libpng, and `tessdata_fast`.
- **Fastlane metadata**: `fastlane/metadata/android/en-US/` and `de-DE/` (`title.txt` <= 50 chars, `short_description.txt` <= 80, `full_description.txt` <= 4000, `changelogs/1.txt` <= 500).
- **F-Droid recipe draft**: `fdroid/io.github.warikoda.vouchercheck.yml` pointing at `https://github.com/WariKoda/VoucherCheck`, `Categories: [Finance Manager]`, `License: GPL-3.0-or-later`, `AntiFeatures: [NonFreeNet]`, building with `-PunsignedRelease`.
- **Release signing**: local signed GitHub APKs use gitignored `key.properties` and a permanent local keystore outside git; F-Droid builds pass `-PunsignedRelease` (details in `docs/signing.md`).

## Future Ideas / Roadmap

Items intentionally left out of v1.0.0:

- **Custom provider URLs**: let users add custom HTTPS balance-check pages (name, URL, optional PIN length) operating in copy-bar-only mode with manual balance entry.
- **REWE support**: add REWE back to the built-in catalog if `kartenwelt.rewe.de` restores online checks and selectors pass device verification.
- **Per-ABI APK splits**: reduce download size (~18 MB from `tesseract4android-openmp` + `eng.traineddata` across four ABIs) if needed for GitHub or F-Droid distribution.
