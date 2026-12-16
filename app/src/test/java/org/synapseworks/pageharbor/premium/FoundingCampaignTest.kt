package org.synapseworks.pageharbor.premium

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class FoundingCampaignTest {
    private val start = LocalDate.of(2026,11,30)
    private val campaign = FoundingCampaign(start)
    private fun day(number: Int) = start.plusDays(number - 1L)

    @Test fun commonCalendarForBothEarlyAndLastDayFounders() {
        assertEquals(OfferStage.UPCOMING,campaign.stage(day(0),null,false))
        for (day in listOf(1,30)) assertEquals(OfferStage.JOIN,campaign.stage(day(day),null,false))
        for (joined in listOf(day(1),day(30))) {
            for (day in listOf(30,31,60)) assertEquals(OfferStage.PREVIEW,campaign.stage(day(day),joined,false))
            for (day in listOf(61,90)) assertEquals(UnlockPrice.FOUNDER,campaign.stage(day(day),joined,false).price)
            assertEquals(UnlockPrice.REGULAR,campaign.stage(day(91),joined,false).price)
        }
    }

    @Test fun missingAndOutOfWindowEnrollmentNeverGetDiscount() {
        for (joined in listOf(null,day(0),day(31))) {
            for (day in listOf(31,60,61,90)) assertEquals(OfferStage.ENROLLMENT_CLOSED,campaign.stage(day(day),joined,false))
            assertEquals(UnlockPrice.REGULAR,campaign.stage(day(91),joined,false).price)
        }
    }

    @Test fun ownershipOutlastsCalendarAndNeverQuotesAnotherPurchase() {
        for (day in listOf(1,30,60,61,90,91,730)) {
            val state = campaign.stage(day(day),null,true)
            assertEquals(OfferStage.OWNED,state)
            assertNull(state.price)
        }
    }
}
