package io.github.warikoda.vouchercheck.provider

import kotlinx.serialization.Serializable

@Serializable
data class BalanceTableSelectors(
    val rows: String,
    val label: String,
    val labelText: String,
    val value: String,
)

@Serializable
data class AutofillSelectors(
    val numberFields: List<String>,
    val pinField: String? = null,
    val resultContainer: String? = null,
    val balance: String? = null,
    val balanceTable: BalanceTableSelectors? = null,
    val expiry: String? = null,
    val status: String? = null,
    val errors: List<String> = emptyList(),
) {
    init {
        require(numberFields.isNotEmpty())
        require(if (resultContainer == null) balance == null && balanceTable == null
            else (balance != null) xor (balanceTable != null))
    }
}
