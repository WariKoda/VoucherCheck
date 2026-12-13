package io.github.warikoda.vouchercheck.result

/** [previousResult] is the entry a duplicate replaced; it is null for a card seen the first time. */
data class RecordOutcome(val tally: SessionTally, val wasDuplicate: Boolean, val previousResult: BalanceResult?)

@ConsistentCopyVisibility
data class SessionTally private constructor(
    val results: List<BalanceResult>,
    val totalCents: Long,
    val unreadableCount: Int,
) {
    val cardCount: Int get() = results.size

    fun findByFingerprint(fingerprint: String?): BalanceResult? =
        fingerprint?.let { wanted -> results.firstOrNull { it.fingerprint == wanted } }

    /** A card already in the session is replaced in place so it counts once, with its latest result. */
    fun record(result: BalanceResult): RecordOutcome {
        val previous = findByFingerprint(result.fingerprint)
        val updated = if (previous == null) results + result else results.map { if (it === previous) result else it }
        return RecordOutcome(of(updated), previous != null, previous)
    }

    fun add(result: BalanceResult): SessionTally = record(result).tally

    companion object {
        val EMPTY = SessionTally(emptyList(), 0, 0)

        private fun of(results: List<BalanceResult>): SessionTally = SessionTally(
            results,
            results.fold(0L) { sum, entry -> Math.addExact(sum, entry.amount?.cents ?: 0L) },
            results.count { it.amount == null },
        )
    }
}
