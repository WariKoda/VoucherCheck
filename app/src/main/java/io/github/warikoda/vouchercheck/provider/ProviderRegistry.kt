package io.github.warikoda.vouchercheck.provider

import io.github.warikoda.vouchercheck.card.NumberFormat
import io.github.warikoda.vouchercheck.provider.ProviderId.*
import io.github.warikoda.vouchercheck.provider.ScanLayoutSpec.*

object ProviderRegistry {
    private const val LIDL_WIDGET = ".AGiftyBalanceCheck__"
    private val splitSelectors = AutofillSelectors(
        numberFields = listOf("#cardNumber1", "#cardNumber2"),
        pinField = "#pin",
        resultContainer = ".result-wrapper",
        balance = ".remaining-balance .amount",
        expiry = ".expiry-date",
        status = ".status",
        errors = listOf(".error-message"),
    )

    val all: List<ProviderConfig> = listOf(
        ProviderConfig(
            LIDL, "Lidl", "https://www.lidl.de/c/lidl-geschenkkarten/s10007775",
            NumberFormat.Gs1OrPlain(mapOf("90" to 18, "91" to 20)),
            pinLength = 4, scanLayout = ABOVE_BARCODE_RIGHT,
            verification = SelectorVerificationState.VERIFIED_LIVE,
            reloadOnNextCard = true,
            selectors = AutofillSelectors(
                numberFields = listOf("${LIDL_WIDGET}input-card-number input"),
                pinField = "${LIDL_WIDGET}input-pin input",
                resultContainer = "${LIDL_WIDGET}results",
                balance = "${LIDL_WIDGET}result-balance ${LIDL_WIDGET}result_value",
                expiry = "${LIDL_WIDGET}result-expires ${LIDL_WIDGET}result_value",
                status = "${LIDL_WIDGET}result-status ${LIDL_WIDGET}result_value",
                errors = listOf(
                    "${LIDL_WIDGET}alert-error-validation",
                    "${LIDL_WIDGET}alert-error-connection",
                    "${LIDL_WIDGET}alert-frcCaptcha",
                ),
            ),
        ),
        ProviderConfig(
            ALDI, "ALDI Süd & Nord", "https://www.helaba.com/de/aldi",
            NumberFormat.Gs1OrPlain(mapOf("90" to 20, "91" to 20), epayNumberLength = 20),
            pinLength = 4, scanLayout = ABOVE_BARCODE_RIGHT, thirdPartyCookies = true,
            allowedOrigins = setOf("https://www.helaba.com", "https://aldi-balance.epayworldwide.com"),
            selectors = AutofillSelectors(
                numberFields = listOf("input[name=\"cardnumberfield\"]"),
                pinField = "input[name=\"pin\"]",
                resultContainer = "#response",
                balanceTable = BalanceTableSelectors("#response tr", ".label", "Guthaben", ".wert"),
            ),
        ),
        ProviderConfig(
            ALDI_NORD_EINKAUF, "ALDI Nord Einkaufsgutschein", "https://precision-card.epayworldwide.com/signin",
            NumberFormat.FreeText(8..30), pinLength = 4, scanLayout = ABOVE_BARCODE_RIGHT,
            confirmScannedNumber = true,
        ),
        ProviderConfig(
            ACTION, "Action", "https://www.action.com/de-de/giftcard/",
            NumberFormat.FreeText(8..30), confirmScannedNumber = true,
        ),
        ProviderConfig(
            WOOLWORTH, "Woolworth", "https://woolworth.de/sortiment/gutscheine",
            NumberFormat.FreeText(4..30), confirmScannedNumber = true,
            selectors = AutofillSelectors(
                numberFields = listOf("input[name=\"tx_woolworthvoucher_search[search][voucherNumber]\"]"),
            ),
        ),
        ProviderConfig(
            EDEKA, "EDEKA & Marktkauf", "https://evci.pin-host.com/evci/#/guthabenabfrage",
            NumberFormat.FixedPrefixSplit("4041578", 6), pinLength = 4,
            scanLayout = BELOW_BARCODE, selectors = splitSelectors,
        ),
        ProviderConfig(
            BUDNI, "Budni", "https://evci.pin-host.com/bvci/#/guthabenabfrage",
            NumberFormat.FixedPrefixSplit("40415781", 5), selectors = splitSelectors.copy(pinField = null),
        ),
        ProviderConfig(
            DM, "dm", "https://www.dm.de/services/services-im-markt/geschenkkarten#abfrage-guthaben",
            NumberFormat.Digits(setOf(8, 24)), pinLength = 4, scanLayout = FREE_CROP,
            selectors = AutofillSelectors(
                numberFields = listOf("#credit-checker-printedCreditKey-input"),
                pinField = "#credit-checker-verificationCode-input",
                resultContainer = "[data-dmid=\"credit-checker-banner-balance-positive-content\"]",
                balance = "[data-dmid=\"credit-checker-balance-value\"]",
                errors = listOf("[data-dmid=\"credit-checker-banner-balance-error-content\"]"),
            ),
        ),
        ProviderConfig(
            MUELLER, "Müller", "https://www.mueller.de/service/geschenkgutscheine",
            NumberFormat.Digits(setOf(16)), pinLength = 4, scanLayout = FREE_CROP,
            confirmScannedNumber = true, numberTextRegion = RelativeRect(.10f, .55f, .90f, .80f),
        ),
    )
    private val byId = all.associateBy { it.id }

    operator fun get(id: ProviderId): ProviderConfig = byId.getValue(id)
}
