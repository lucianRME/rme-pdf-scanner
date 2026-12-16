package org.synapseworks.pageharbor.premium

import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PlayConnectionDeviceTest {
    @Test fun catalogDistinguishesMissingProductFromConnectionFailure() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext
        val offer = requireNotNull(foundingOffer(app))
        val before = offer.stage()
        val result = PlayStoreReader(app).checkPrices()
        instrumentation.sendStatus(2, Bundle().apply { putString("catalogResult", result) })
        assertTrue(result, result.startsWith("Google Play did not return the premium product") ||
            result.startsWith("Google Play returned no matching product") || result.startsWith("Regular"))
        assertEquals(before, offer.stage())
    }

    @Test fun localPricesRequireAnExactAndUnambiguousDiscount() {
        val regular = CatalogPrice(null, "14,99 €", "EUR", 14_990_000)
        val founder = CatalogPrice("founder", "9,99 €", "EUR", 9_990_000)
        assertEquals("Regular · 14,99 €\nFounder · 9,99 €", LibraryCatalog.summary(listOf(founder, regular)))
        val unavailable = "Regular · 14,99 €\nFounder discount unavailable"
        for (invalid in listOf(
            emptyList(), listOf(founder.copy(offerId = "other")), listOf(founder, founder),
            listOf(founder.copy(currency = "USD")), listOf(founder.copy(micros = regular.micros)),
            listOf(founder.copy(display = "")), listOf(founder.copy(micros = 0))
        )) assertEquals(unavailable, LibraryCatalog.summary(listOf(regular) + invalid))
        assertEquals("Regular price unavailable\nFounder discount unavailable",
            LibraryCatalog.summary(listOf(regular, regular, founder)))
    }

    @Test fun readOnlyConnectionDoesNotAlterPremium() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext
        assertTrue(app.packageName.endsWith(".phase2test"))
        val offer = requireNotNull(foundingOffer(app))
        val before = offer.stage()
        val message = (app as ReadOnlyPurchaseCheck).checkStore()
        instrumentation.sendStatus(2, Bundle().apply { putString("storeResult", message) })
        assertEquals(before, offer.stage())
        assertEquals("Google Play answered the test app’s purchase query. Access is unchanged.", message)
    }
}
