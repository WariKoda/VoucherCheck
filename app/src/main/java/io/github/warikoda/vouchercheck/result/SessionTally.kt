package io.github.warikoda.vouchercheck.result

@ConsistentCopyVisibility
data class SessionTally private constructor(
    val results: List<BalanceResult>,
    val totalCents: Long,
    val unreadableCount: Int,
) {
    val cardCount: Int get() = results.size

    fun add(result: BalanceResult): SessionTally = SessionTally(
        results + result,
        Math.addExact(totalCents, result.amount?.cents ?: 0L),
        unreadableCount + if (result.amount == null) 1 else 0,
    )

    companion object {
        val EMPTY = SessionTally(emptyList(), 0, 0)
    }
}
