package org.synapseworks.pageharbor.premium

import java.time.LocalDate

internal enum class OfferStage { UPCOMING, JOIN, PREVIEW, ENROLLMENT_CLOSED, FOUNDER, REGULAR, OWNED }
internal enum class UnlockPrice(val label: String) { FOUNDER("€9.99"), REGULAR("€14.99") }

internal data class FoundingCampaign(val launch: LocalDate) {
    val joinEnd: LocalDate = launch.plusDays(29)
    val previewEnd: LocalDate = launch.plusDays(59)
    val discountStart: LocalDate = previewEnd.plusDays(1)
    val discountEnd: LocalDate = launch.plusDays(89)

    fun stage(today: LocalDate, joined: LocalDate?, owned: Boolean): OfferStage {
        val founder = joined != null && joined in launch..joinEnd && joined <= today
        return when {
            owned -> OfferStage.OWNED
            today < launch -> OfferStage.UPCOMING
            founder && today <= previewEnd -> OfferStage.PREVIEW
            today <= joinEnd -> OfferStage.JOIN
            today <= previewEnd -> OfferStage.ENROLLMENT_CLOSED
            today <= discountEnd -> if (founder) OfferStage.FOUNDER else OfferStage.ENROLLMENT_CLOSED
            else -> OfferStage.REGULAR
        }
    }
}

internal val OfferStage.price: UnlockPrice? get() = when (this) {
    OfferStage.FOUNDER -> UnlockPrice.FOUNDER
    OfferStage.REGULAR -> UnlockPrice.REGULAR
    else -> null
}
