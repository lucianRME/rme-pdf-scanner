package org.synapseworks.pageharbor.premium

internal data class CatalogPrice(val offerId: String?, val display: String, val currency: String, val micros: Long) {
    val usable get() = display.isNotBlank() && currency.isNotBlank() && micros > 0
}

internal object LibraryCatalog {
    const val PRODUCT = "rme_library_premium"
    const val BUY = "lifetime"
    const val FOUNDER = "founder"

    fun select(prices: List<CatalogPrice>, tier: UnlockPrice): CatalogPrice? {
        val regular = prices.singleOrNull { it.offerId == null }?.takeIf { it.usable }
        if (tier == UnlockPrice.REGULAR) return regular
        return prices.singleOrNull { it.offerId == FOUNDER }?.takeIf {
            it.usable && regular != null && it.currency == regular.currency && it.micros < regular.micros
        }
    }

    fun summary(prices: List<CatalogPrice>): String {
        val regular = select(prices, UnlockPrice.REGULAR)
        val founder = select(prices, UnlockPrice.FOUNDER)
        return listOf(
            regular?.let { "Regular · ${it.display}" } ?: "Regular price unavailable",
            founder?.let { "Founder · ${it.display}" } ?: "Founder discount unavailable"
        ).joinToString("\n")
    }
}
