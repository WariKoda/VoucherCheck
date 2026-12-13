# Provider Research: Online Gift Card Balance Checks

Last updated: 2026-12-13. Reference for the VoucherCheck provider catalog and the basis for `ProviderCatalog` in `docs/implementation-plan.md`.

Every fact carries a verification status:

- **verified 2026-12-13**: confirmed on 2026-12-13 via HTTP request (Android Chrome User-Agent) or client-bundle inspection.
- **pre-research**: gathered in earlier manual inspection (card photos, live browser inspection, third-party sources) and not re-fetched on 2026-12-13 for the reason noted.
- **reference (`milangress/outis`)**: starting card format or DOM selector taken from the public MIT-licensed desktop project `milangress/outis`; treated as unverified (`SELECTORS_UNVERIFIED`) until confirmed on a device.
- **open**: unknown until checked on a device with a physical card; tracked in the device verification list at the end.

All example card numbers and PINs in this document and in tests are synthetic. They follow the real structure without belonging to any issued card. Real card numbers, PINs, and card photos stay out of the repository.

## Inclusion Rule for the Active Catalog

A retailer enters the active catalog when an anonymous online balance check exists without a customer account and works at research time. Retailers restricted to in-store POS checks, mandatory account login, or temporarily disabled portals appear only under **Excluded Providers**.

## Overview

| ID | Provider | Check URL | Card Number | PIN | Bot Protection | DOM Status |
|---|---|---|---|---|---|---|
| `lidl` | Lidl | `https://www.lidl.de/c/lidl-geschenkkarten/s10007775` | 18 digits (GS1 AI `90`) or 20 digits (GS1 AI `91`) | 4 digits, top right | Friendly Captcha | verified 2026-12-13 |
| `aldi` | ALDI Süd & ALDI Nord (Gift Card) | `https://www.helaba.com/de/aldi` (iframe `https://aldi-balance.epayworldwide.com`) | 20 digits (38-digit barcode with 18-digit prefix) | 4 digits, top right | Incapsula + image CAPTCHA | reference (`outis`), unverified |
| `aldi_nord_einkauf` | ALDI Nord (Shopping Voucher) | `https://precision-card.epayworldwide.com/signin` | printed below barcode, length open | 4 digits (PIN-less variant possible) | Incapsula, CAPTCHA type open | open |
| `action` | Action | `https://www.action.com/de-de/giftcard/` | length open | none | Google reCAPTCHA | partially verified 2026-12-13 |
| `woolworth` | Woolworth | `https://woolworth.de/sortiment/gutscheine` | voucher code, format open | none | none | verified 2026-12-13 |
| `edeka` | EDEKA & Marktkauf | `https://evci.pin-host.com/evci/#/guthabenabfrage` | 32-digit GS1-128 (`0104041578` + 6 + `21` + 14) or printed `4041578` + 6 + 14 | 4 digits, below barcode | client-side text CAPTCHA + honeypot | verified 2026-12-13 |
| `budni` | Budni | `https://evci.pin-host.com/bvci/#/guthabenabfrage` | 32-digit GS1-128 (`01040415781` + 5 + `21` + 14) or printed `40415781` + 5 + 14 | none | client-side text CAPTCHA + honeypot | verified 2026-12-13 |
| `dm` | dm | `https://www.dm.de/services/services-im-markt/geschenkkarten#abfrage-guthaben` | 8 or 24 digits (24-digit cards commonly start with `905100`) | 4 digits, position open | reCAPTCHA Enterprise | reference (`outis`), unverified |
| `mueller` | Müller | `https://www.mueller.de/service/geschenkgutscheine` | 16-digit Online-ID | 4 digits | WAF (HTTP 403 for curl) | open |

## Lidl

URL: `https://www.lidl.de/c/lidl-geschenkkarten/s10007775` (HTTP 200 on 2026-12-13, 755,858 bytes).

### Card Layout and Both Generations

Two Lidl card generations are in circulation:

- **18-digit generation (pre-research, physical card photos):**
  - Top left above barcode: 18-digit `Seriennr.` grouped in blocks. Not used for balance checks; must never be confused with the card number.
  - Top right above barcode: 4-digit scratch-off PIN.
  - Center: Code-128 barcode encoding 36 digits in GS1-128 structure `01` + 14-digit GTIN (`04067534010000`) + AI `90` + 18-digit card number.
  - Below barcode: the 18-digit card number in print.
  - Synthetic example: barcode `010406753401000090013900000000000043` (or HRI `(01)04067534010000(90)013900000000000043`), card number `013900000000000043`.
- **20-digit generation (reference `milangress/outis`):**
  - Center: Code-128 barcode encoding 38 digits in GS1-128 structure `01` + 14-digit GTIN (e.g. `04053868200388`) + AI `91` + 20-digit card number (often matching `[1-9]0000120\d{12}`).
  - Below barcode: the 20-digit card number in print.
  - Synthetic example: barcode `01040538682003889180000120123456789012` (or HRI `(01)04053868200388(91)80000120123456789012`), card number `80000120123456789012`.

Scanner output: with `TextMode.HRI` (the Android wrapper default), `zxing-cpp` returns parenthesized GS1 strings such as `(01)04067534010000(90)013900000000000043` or `(01)04053868200388(91)80000120123456789012`. Source evidence: `core/src/Content.cpp` (`TextMode::HRI` calls `HRIFromGS1` on `ContentType::GS1`) and `test/unit/GS1Test.cpp` (`HRIFromGS1("00123456789012345678") == "(00)123456789012345678"`) at tag `v3.2.2`. Because a card barcode may omit the FNC1 GS1 marker, the Lidl parser accepts HRI parenthesized GS1-128, plain 36- or 38-digit GS1-128 (with optional `\u001D` group separator), and raw 18- or 20-digit numbers.

### Form Selectors (verified 2026-12-13 in served HTML)

- Vue widget rooted at `.AGiftyBalanceCheck`.
- Card number input: `.AGiftyBalanceCheck__input-card-number input` (accepts 18 to 20 digits, placeholder `GUTSCHEIN`).
- PIN input: `.AGiftyBalanceCheck__input-pin input` (4 digits, placeholder `PIN`; adjacent `.AGiftyBalanceCheck__show-pin-checkbox`).
- CAPTCHA (never touched): `.frc-captcha.AGiftyBalanceCheck__frcCaptcha` (Friendly Captcha, `data-sitekey` present).
- Submit / reset buttons (never clicked): `JETZT ABFRAGEN` (`.AGiftyBalanceCheck button.ods-button--primary`) and `LÖSCHEN`.
- Result container: `.AGiftyBalanceCheck__results`.
- Result values:
  - Balance: `.AGiftyBalanceCheck__result-balance .AGiftyBalanceCheck__result_value`
  - Status: `.AGiftyBalanceCheck__result-status .AGiftyBalanceCheck__result_value`
  - Expiry: `.AGiftyBalanceCheck__result-expires .AGiftyBalanceCheck__result_value`
- Observed status strings (pre-research): `Aktiv`, `Inaktiv`, `Abgelaufen`, `Ready, not redeemed`.
- Error containers: `.AGiftyBalanceCheck__alert-error-validation`, `.AGiftyBalanceCheck__alert-error-connection`, `.AGiftyBalanceCheck__alert-frcCaptcha`.
- Auxiliary classes: `.AGiftyBalanceCheck__loading-spinner`, `.AGiftyBalanceCheck--hidden`.

Because Vue binds inputs through `v-model`, assigning `el.value` directly is not enough. The bridge script sets the value through the native `HTMLInputElement.prototype.value` setter and dispatches bubbling `input` and `change` events. Device testing confirms Vue picks up the change.

## ALDI Süd and ALDI Nord: Gift Card

Issuer: Helaba; processor: epay (pre-research).

Entry URL: `https://www.helaba.com/de/aldi` (HTTP 200 on 2026-12-13). The page embeds an iframe with `data-name="epay_giftcard"` and `data-src="https://aldi-balance.epayworldwide.com"`, titled "Guthabenabfrage ALDI-Geschenkgutschein". Using `data-src` means the iframe loads only after accepting the cookie banner category `epay_giftcard`.

Direct CLI requests to `https://aldi-balance.epayworldwide.com` return a 212-byte Imperva Incapsula challenge page (`/_Incapsula_Resource`, verified 2026-12-13).

Card layout (pre-research from Helaba's sample graphic `helaba_aldi_barcode_beispiel`, still embedded on 2026-12-13): same geometry as Lidl. 18-digit `Seriennr.` top left (ignore), 4-digit PIN top right, 1D barcode in the center, 20-digit `Gutscheinnr.` below the barcode (sample on graphic: `1234 4567 8987 6543 3210`). Reference `milangress/outis` shows 38-digit barcodes composed of an 18-digit prefix followed by the 20-digit card number (e.g. matching `[1-9]00000001171\d{8}`).

### Starting Selectors (reference `milangress/outis`, `SELECTORS_UNVERIFIED`)

Inside the epay iframe (`balance.php` on `https://aldi-balance.epayworldwide.com`):

- Card number input: `input[name="cardnumberfield"]` (class `.cardnumberfield`, `maxlength="38"`, `pattern="[0-9 ]{18,38}"`).
- PIN input: `input[name="pin"]` (class `.pin`, `#myPw`, `maxlength="4"`).
- CAPTCHA (never touched): `img[src*="captcha.php"]`, `input[name="input"]`.
- Submit button (never clicked): `input[name="check"]`.
- Result container: `#response` (table rows `#response tr` where `.label` contains `Guthaben` and `.wert` holds the balance amount).

Open checks for device verification:

- Confirm whether `aldi-balance.epayworldwide.com` still serves `balance.php` with these selectors inside the Helaba iframe under Incapsula.
- Verify whether direct loading of `https://aldi-balance.epayworldwide.com` works in Android WebView or whether Helaba's host page is required.
- Confirm exact error markup for invalid card numbers and CAPTCHA errors.

Until verified on a device, the profile remains `SELECTORS_UNVERIFIED`, so the copy bar stays permanently visible alongside auto-fill.

## ALDI Nord: Shopping Voucher

Info page: `https://www.aldi-nord.de/kundeninformationen/gutschein-abfrage.html` (HTTP 200 on 2026-12-13), which links to `https://precision-card.epayworldwide.com/signin` (customer service per T&Cs: epay).

The ALDI Nord instructions describe entering the voucher number printed below the barcode and a 4-digit PIN, followed by solving a displayed challenge; a second instruction block omits the PIN step, so both PIN and PIN-less variants appear to exist.

`https://precision-card.epayworldwide.com/signin` is a single-page app (`<div id="app">`, bundle `/assets/index-101e140f.js`, title "epay - Balance Check") behind Incapsula (verified 2026-12-13). Pre-research observed `Card Number` and `PIN` inputs, though the exact DOM selectors and CAPTCHA widget could not be extracted via curl. Because the app never touches CAPTCHAs, only the input and result selectors need device inspection. The profile ships as `COPY_BAR_ONLY` until verified on a device.

## Action

URL: `https://www.action.com/de-de/giftcard/` (HTTP 200 on 2026-12-13).

Served HTML (verified 2026-12-13):

- `<div id="recaptcha-widget"></div>` with a `recaptchaSiteKey` property (Google reCAPTCHA).
- Embedded translation strings: `giftcard_input_label` ("Kartennummer"), `giftcard_button` ("Guthaben überprüfen"), `giftcard_balance_label` ("Das Guthaben beträgt:").
- No PIN.

The form renders client-side from React Server Components data, so no input or result CSS selectors appear in the static HTML. Open items: digit length, barcode symbology, and client-rendered selectors. The profile starts as `COPY_BAR_ONLY` with user confirmation of the scanned code.

## Woolworth

URL: `https://woolworth.de/sortiment/gutscheine` (HTTP 200 on 2026-12-13).

TYPO3 form (verified 2026-12-13):

- `<form name="search" class="form form-voucher-search" action="/sortiment/gutscheine" method="post">`
- Input: `input[name="tx_woolworthvoucher_search[search][voucherNumber]"]` (screen-reader label "Dein Gutscheincode").
- Submit button (never clicked): `tx_woolworthvoucher_search[Guthaben anzeigen]` ("Guthaben anzeigen").
- Hidden HMAC token: `tx_woolworthvoucher_search[__trustedProperties]`.
- Error container after button: `voucherNumber-error-…`.
- No PIN and no CAPTCHA in served HTML.

Even without a CAPTCHA, the user taps "Guthaben anzeigen" manually. The app never submits forms automatically. Open items: code format (numeric or alphanumeric), card barcode layout, and post-submission result markup. Ships as `SELECTORS_UNVERIFIED` with `result = null`.

## EDEKA and Marktkauf (`evci`)

Entry page: `https://www.edeka.de/services/gutscheinkarte` (A1 Bank, HTTP 403 for curl on 2026-12-13). Balance check SPA: `https://evci.pin-host.com/evci/#/guthabenabfrage` (HTTP 200, Angular app, bundle `main-DL52S3G3.js`, 484,820 bytes, verified 2026-12-13).

Tenant config extracted from the bundle (verified 2026-12-13):

```text
{id:"evci", pathSegment:"evci",
 card:{eanNumberPrefix:"4041578", eanInputLength:6, ctidPrefix:"EVCI"},
 features:{requiresPin:true}, branding:{title:"EDEKA-Gutscheinkarten", ...}}
```

### Card Format and 32-Digit GS1-128 Barcode

- **32-digit GS1-128 barcode**: `0104041578` (AI `01` + GTIN-14 leading `0` + prefix `4041578`) + 6-digit `part1` + `21` (AI `21`, serial) + 14-digit `part2`.
  - Synthetic GS1-128 example: `01040415781234562112345678901234` (HRI `(01)04041578123456(21)12345678901234`).
  - Extracted fields: `part1 = "123456"`, `part2 = "12345678901234"`.
- **Printed digits below barcode (27 digits)**: fixed prefix `4041578` (7 digits) + 6-digit `part1` + 14-digit `part2`.
  - Synthetic printed example: `404157812345612345678901234`.
- **Prefixless manual entry (20 digits)**: 6-digit `part1` + 14-digit `part2`.
- **PIN**: 4 digits, printed below the barcode (`PinHintPosition.BELOW_BARCODE`), unlike Lidl and ALDI.

### Form and Result Selectors (verified 2026-12-13 in bundle; `SELECTORS_UNVERIFIED` until device test)

- Number inputs: `#cardNumber1` (6 digits), `#cardNumber2` (14 digits).
- PIN input: `#pin` (4 digits; validation error text "Diese Eingabe erfordert 4 Zahlen").
- Submit button (never clicked): `.verify-button`.
- Error message: `.error-message` (observed texts: "Ungültige Kartennummer oder PIN", "Die Karte ist nicht aktiviert.", "Vervollständigen Sie das Captcha.", "Serverfehler! Bitte versuchen Sie es später.").
- Result route `/saldo` (app routes `guthabenabfrage` and `saldo`):
  - Containers: `.result-wrapper`, `.result-content`
  - Remaining balance: `.remaining-balance .amount`
  - Expiry date: `.expiry-date` (formatted `dd.MM.yyyy`)
  - Status: `.status`
  - Original voucher amount: `.voucher-amount`
  - Missing card data notice: `.no-card-data`

Note on bundle quirk: the Angular helper text computes remaining digits for part 1 using `5 - cardNumberPart1.length` even though `evci` sets `eanInputLength: 6`. This affects only the hint text on the retailer page, not the 6-digit input.

### CAPTCHA and Honeypot

Earlier pre-research noted hCaptcha, but the current bundle contains no hCaptcha, reCAPTCHA, Friendly Captcha, or Turnstile integration. Instead, an Angular component generates a 6-character client-side challenge (`generateCaptcha()`, `captchaValue`, `captchaInput`) with speech synthesis support and checks it via `verifyCaptcha()`. A hidden field `captchaInput2` acts as a honeypot: populating it fails verification.

Although reading `captchaValue` from the DOM would be trivial, VoucherCheck leaves both `captchaInput` and `captchaInput2` completely untouched. The user solves the CAPTCHA and submits the form manually.

## Budni (`bvci`)

Uses the identical Angular app and byte-identical bundle `main-DL52S3G3.js` at `https://evci.pin-host.com/bvci/#/guthabenabfrage` (verified 2026-12-13).

Tenant config extracted from the bundle (verified 2026-12-13):

```text
{id:"bvci", pathSegment:"bvci",
 card:{eanNumberPrefix:"40415781", eanInputLength:5, ctidPrefix:"BVCI"},
 features:{requiresPin:false}, branding:{title:"Budni-Gutscheinkarten", ...}}
```

- **32-digit GS1-128 barcode**: `01040415781` (AI `01` + `0` + prefix `40415781`) + 5-digit `part1` + `21` + 14-digit `part2`.
  - Synthetic GS1-128 example: `01040415781123452112345678901234` (HRI `(01)04041578112345(21)12345678901234`).
  - Extracted fields: `part1 = "12345"`, `part2 = "12345678901234"`.
- **Printed digits (27 digits)**: `40415781` + 5 + 14. Prefixless manual entry (19 digits): 5 + 14.
- **No PIN** (`requiresPin: false`).
- **Selectors**: `#cardNumber1`, `#cardNumber2`, `.verify-button` (never clicked), `.error-message`, and `/saldo` result selectors (`.result-wrapper`, `.result-content`, `.remaining-balance .amount`, `.expiry-date`, `.status`, `.voucher-amount`, `.no-card-data`). Client-side CAPTCHA (`captchaInput`) and honeypot (`captchaInput2`) remain untouched.

## dm

URL: `https://www.dm.de/services/services-im-markt/geschenkkarten#abfrage-guthaben` (HTTP 200 on 2026-12-13).

The page is a single-page app (`<div id="app">`) loading `https://www.google.com/recaptcha/enterprise.js?render=…` (reCAPTCHA Enterprise, verified 2026-12-13). Static HTML does not include the form markup.

Card format: 8- or 24-digit card number (24-digit cards commonly start with `905100` per `milangress/outis`) and a 4-digit scratch-off PIN. Because the PIN position varies across card designs and was not verified on a physical card, the scanner uses `FREE_CROP` with a draggable PIN crop rectangle.

### Starting Selectors (reference `milangress/outis`, `SELECTORS_UNVERIFIED`)

- Card number input: `#credit-checker-printedCreditKey-input`
- PIN input: `#credit-checker-verificationCode-input`
- Submit button (never clicked): `#credit-checker-form-button-submit`
- Result container: `[data-dmid="credit-checker-banner-balance-positive-content"]`
- Balance value: `[data-dmid="credit-checker-balance-value"]`
- Error container: `[data-dmid="credit-checker-banner-balance-error-content"]`

Open items: confirm these selectors against the live SPA on device, verify 8-digit vs. 24-digit barcode formats, and observe reCAPTCHA Enterprise behavior in Android WebView.

## Müller

URL: `https://www.mueller.de/service/geschenkgutscheine` (HTTP 403 for curl on 2026-12-13 due to WAF).

Pre-research (browser inspection): 16-digit "Online-ID", 4-digit "PIN", and submit button "Jetzt prüfen".

Because the 16-digit Online-ID may differ from the POS barcode payload, the scanner treats any scanned barcode as a proposal and requires confirmation (`confirmScannedNumber = true`), backed by digit-pad entry and movable-frame OCR (`numberTextRegion` + `pinRegion` with `FREE_CROP`). Ships as `COPY_BAR_ONLY` until selectors are captured behind the WAF on a device.

## Excluded Providers

| Provider | Reason | Evidence |
|---|---|---|
| Netto Marken-Discount | No online balance check on `netto-online.de`; the linked paysafecard path does not apply to Netto gift cards | pre-research; HTTP 403 for curl on 2026-12-13 |
| Netto ApS (with the Scottie) | Card back states in-store POS check only | pre-research (card text) |
| Penny | No online check; POS or customer support only | pre-research (Belonio, `kartenwelt.penny.de`); Incapsula 212-byte response on 2026-12-13 |
| Norma | Sells third-party cards only; no own gift card with online balance check | pre-research |
| KiK, TEDi, Rossmann | In-store POS balance check only | pre-research |
| REWE | `kartenwelt.rewe.de` (epay, normally 13 digits + 4-digit PIN) reports online check as temporarily unavailable; parked candidate | pre-research; Incapsula 212-byte response on 2026-12-13 |
| Kaufland | Balance check requires logging into a customer account | verified 2026-12-13: `giftcard.kaufland.com/de_de/contract` section 3.5 requires login at `www.kaufland.de/geschenkkarte` |

REWE can be added to the active catalog if its online check returns and selectors are verified on a device.

## Open-Source References

- **`milangress/outis`** (<https://github.com/milangress/outis>, MIT license): Tauri + Svelte 5 desktop gift-card balance checker for German retailers (`dm`, `lidl`, `aldi`, `rewe`). Referenced solely for public card-number format observations (Lidl 20-digit AI `91` cards, ALDI 18+20 barcode layout, dm `905100` 24-digit format) and starting DOM selectors for ALDI (Helaba/epay `balance.php`) and dm. Outis automates CAPTCHA OCR (`tauri-plugin-outis-captcha-api`) and submits forms automatically (`puppetdriver`); VoucherCheck adopts none of those mechanisms and forbids both.
- **`zxing-cpp`** (<https://github.com/zxing-cpp/zxing-cpp>, Apache-2.0, Maven Central `io.github.zxing-cpp:android:3.2.2`): C++ barcode reader with Android bindings accepting CameraX `ImageProxy` directly. Tag `v3.2.2` defines GS1-128 HRI formatting in `core/src/Content.cpp` and `test/unit/GS1Test.cpp` and builds native libraries with `ANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON` for 16 KB page alignment.
- **`Tesseract4Android`** (<https://github.com/adaptech-cz/Tesseract4Android>, Apache-2.0, JitPack `cz.adaptech.tesseract4android:tesseract4android-openmp:4.9.0`): Android wrapper bundling Tesseract 5.5.1 and Leptonica 1.85.0. Used with `tesseract-ocr/tessdata_fast` `eng.traineddata` (commit `923915d4`, Apache-2.0, 4,113,088 bytes, SHA-256 `7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2`).

## Device Verification Checklist

Each provider carries a `VerificationState`. A provider promotes from `SELECTORS_UNVERIFIED` or `COPY_BAR_ONLY` to `VERIFIED_DOM` only after all items below pass on a physical device. Until then, Screen 3 keeps the copy bar permanently visible.

1. **Lidl**: Native setter fills `.AGiftyBalanceCheck__input-card-number input` and `.AGiftyBalanceCheck__input-pin input` cleanly with Vue `v-model` for both 18-digit (AI `90`) and 20-digit (AI `91`) cards; result selectors read balance, status, and expiry; clarify the real-world meaning of `Ready, not redeemed` on a physical card.
2. **ALDI Süd & ALDI Nord (Gift Card)**: Load Helaba page and direct `aldi-balance.epayworldwide.com` URL in WebView; record Incapsula behavior; verify `input[name="cardnumberfield"]`, `input[name="pin"]`, and `#response` table extraction via `chrome://inspect`; confirm barcode payload on a physical card.
3. **ALDI Nord (Shopping Voucher)**: Inspect `precision-card.epayworldwide.com/signin` in WebView; record input/result selectors, CAPTCHA type, PIN requirement, number length, and barcode content.
4. **Action**: Verify digit length and barcode symbology on a physical card, capture client-rendered input and result selectors, and test Google reCAPTCHA in WebView.
5. **Woolworth**: Verify voucher code format and barcode on a physical card; capture post-POST result markup.
6. **EDEKA & Budni**: Confirm 32-digit GS1-128 scan parsing (`0104041578…` / `01040415781…`), verify Angular `ngModel` binding on `#cardNumber1`, `#cardNumber2`, and `#pin`, confirm `/saldo` result extraction (`.remaining-balance .amount`, `.expiry-date`, `.status`), and check PIN placement below the barcode on a physical EDEKA card.
7. **dm**: Verify `#credit-checker-printedCreditKey-input`, `#credit-checker-verificationCode-input`, and `[data-dmid="credit-checker-balance-value"]` in WebView; check 8-digit vs. 24-digit barcodes, PIN placement, and reCAPTCHA Enterprise behavior.
8. **Müller**: Inspect selectors behind the WAF in WebView; verify Online-ID vs. barcode relationship and PIN placement.
9. **All providers**: Verify cookie banners stay dismissed across `Scan next` within one session and reappear cleanly after `End session` or Settings `Clear now` (confirming complete wipe of cookies and `localStorage`).

## Sources

Fetched on 2026-12-13 unless noted otherwise:

- Lidl: <https://www.lidl.de/c/lidl-geschenkkarten/s10007775>
- Helaba / ALDI: <https://www.helaba.com/de/aldi>, <https://aldi-balance.epayworldwide.com>
- ALDI Nord: <https://www.aldi-nord.de/kundeninformationen/gutschein-abfrage.html>, <https://precision-card.epayworldwide.com/signin>
- Action: <https://www.action.com/de-de/giftcard/>
- Woolworth: <https://woolworth.de/sortiment/gutscheine>
- EDEKA / Budni: <https://www.edeka.de/services/gutscheinkarte>, <https://evci.pin-host.com/evci/>, <https://evci.pin-host.com/evci/main-DL52S3G3.js>, <https://evci.pin-host.com/bvci/>
- dm: <https://www.dm.de/services/services-im-markt/geschenkkarten>
- Müller: <https://www.mueller.de/service/geschenkgutscheine>
- Kaufland: <https://giftcard.kaufland.com/de_de/contract>
- REWE / Penny: <https://kartenwelt.rewe.de>, <https://kartenwelt.penny.de>
- Outis reference: <https://github.com/milangress/outis>
- zxing-cpp GS1-HRI (`v3.2.2`): <https://github.com/zxing-cpp/zxing-cpp/blob/v3.2.2/core/src/Content.cpp>, <https://github.com/zxing-cpp/zxing-cpp/blob/v3.2.2/test/unit/GS1Test.cpp>
- Tesseract4Android & tessdata_fast: <https://github.com/adaptech-cz/Tesseract4Android>, <https://github.com/tesseract-ocr/tessdata_fast>
