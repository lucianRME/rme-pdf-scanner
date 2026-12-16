package org.synapseworks.pageharbor.premium

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.android.billingclient.api.Purchase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.time.LocalDate
import java.util.Base64
import java.util.UUID

class PlayLicenseDeviceTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val name = "fixture-license-" + UUID.randomUUID()
    private val prefs = app.getSharedPreferences(name, Context.MODE_PRIVATE)
    private val key = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    private fun ledger() = VerifiedLibraryPurchase(prefs, app.packageName, key.public)
    private fun receipt(state: Int = 0, ack: Boolean? = false, pkg: String = app.packageName,
                        product: String = LibraryCatalog.PRODUCT, token: String = "fixture-token", quantity: Int = 1): Purchase {
        val data = JSONObject().put("packageName", pkg).put("productId", product).put("purchaseToken", token)
            .put("purchaseState", state).put("quantity", quantity).apply { if (ack != null) put("acknowledged", ack) }.toString()
        val signer = Signature.getInstance("SHA1withRSA")
        signer.initSign(key.private)
        signer.update(data.toByteArray(Charsets.UTF_8))
        return Purchase(data, Base64.getEncoder().encodeToString(signer.sign()))
    }

    @After fun cleanup() { app.deleteSharedPreferences(name) }

    @Test fun persistsBeforeAcknowledgmentAndRecoversAfterInterruption() = runBlocking {
        val first = ledger()
        assertFalse(first.owned)
        val item = receipt()
        try {
            first.reconcile(listOf(item)) {
                assertEquals("fixture-token", it)
                assertTrue(ledger().owned)
                throw CancellationException("fixture interruption")
            }
            fail("Expected cancellation")
        } catch (_: CancellationException) { }
        val restored = ledger()
        assertTrue(restored.owned)
        assertEquals(Delivery.ACK_RETRY, restored.reconcile(listOf(item)) { false })
        var calls = 0
        assertEquals(Delivery.OWNED, restored.reconcile(listOf(item)) { calls++; true })
        assertEquals(Delivery.OWNED, restored.reconcile(listOf(receipt(ack = true))) { error("repeated acknowledgment") })
        assertEquals(1, calls)
        assertEquals(Delivery.OWNED, restored.reconcile(listOf(receipt(ack = null))) { calls++; true })
        assertEquals(2, calls)
        assertEquals(Delivery.ABSENT, restored.reconcile(emptyList()) { error("no purchase") })
        assertFalse(ledger().owned)
    }

    @Test fun pendingInvalidAndAmbiguousReceiptsNeverAcknowledge() = runBlocking {
        val verified = ledger()
        val valid = receipt()
        assertEquals(Delivery.PENDING, verified.reconcile(listOf(receipt(state = 4))) { error("pending") })
        assertFalse(verified.owned)
        for (snapshot in listOf(listOf(Purchase(valid.originalJson, "invalid")), listOf(receipt(pkg = "other.app")),
            listOf(receipt(state = 2)), listOf(receipt(token = "")), listOf(receipt(quantity = 2)), listOf(valid, valid))) {
            assertEquals(Delivery.UNVERIFIED, verified.reconcile(snapshot) { error("unverified") })
            assertFalse(verified.owned)
        }
        assertEquals(Delivery.OWNED, verified.reconcile(listOf(valid)) { true })
        assertEquals(Delivery.UNVERIFIED, verified.reconcile(listOf(Purchase(valid.originalJson, ""))) { error("unverified") })
        assertTrue(ledger().owned)
        assertEquals(Delivery.PENDING, verified.reconcile(listOf(receipt(state = 4))) { error("pending") })
        assertFalse(ledger().owned)
        assertEquals(Delivery.ABSENT, verified.reconcile(listOf(receipt(product = "unrelated"))) { error("other product") })
    }

    @Test fun restoredSignedPurchaseUnlocksNewWorkAndRefundClosesIt() = runBlocking {
        val start = LocalDate.of(2010,1,1)
        val cache = ledger()
        val offer = FoundingOffer(app, FoundingCampaign(start), { start.plusDays(100) }, null) { cache.owned }
        try {
            assertEquals(OfferStage.REGULAR, offer.stage())
            assertEquals(Delivery.OWNED, cache.reconcile(listOf(receipt())) { true })
            offer.requireNewWork()
            assertEquals(OfferStage.OWNED, offer.stage())
            cache.reconcile(emptyList()) { error("empty") }
            try { offer.requireNewWork(); fail("Refund must close new premium creation") } catch (_: PreviewRequired) { }
        } finally { app.deleteSharedPreferences("founding-library-" + start) }
    }

    // Invoke twice in separate instrumentation processes with the same unique run ID.
    @Test fun signedDeliveryAcrossProcessRestart() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        val run = args.getString("licenseRestartRun")
        org.junit.Assume.assumeTrue(run != null && run.matches(Regex("[0-9a-f]{32}")))
        val fixture = "fixture-license-restart-" + run
        val saved = app.getSharedPreferences(fixture, Context.MODE_PRIVATE)
        val pid = android.os.Process.myPid()
        when (args.getString("licenseRestartPhase")) {
            "deliver" -> {
                assertTrue(saved.all.isEmpty())
                assertTrue(saved.edit().putInt("writer", pid)
                    .putString("public", Base64.getEncoder().encodeToString(key.public.encoded)).commit())
                val writer = VerifiedLibraryPurchase(saved, app.packageName, key.public)
                assertEquals(Delivery.ACK_RETRY, writer.reconcile(listOf(receipt())) { false })
            }
            "recover" -> try {
                assertNotEquals(pid, saved.getInt("writer", pid))
                val verificationKey = java.security.KeyFactory.getInstance("RSA").generatePublic(
                    java.security.spec.X509EncodedKeySpec(Base64.getDecoder().decode(requireNotNull(saved.getString("public", null)))))
                val reader = VerifiedLibraryPurchase(saved, app.packageName, verificationKey)
                assertTrue(reader.owned)
                val signed = Purchase(requireNotNull(saved.getString("receipt", null)), requireNotNull(saved.getString("signature", null)))
                var retried = false
                assertEquals(Delivery.OWNED, reader.reconcile(listOf(signed)) { retried = true; true })
                assertTrue(retried)
                val fresh = VerifiedLibraryPurchase(prefs, app.packageName, verificationKey)
                assertFalse(fresh.owned)
                assertEquals(Delivery.OWNED, fresh.reconcile(listOf(signed)) { true })
                assertTrue(fresh.owned)
            } finally { app.deleteSharedPreferences(fixture) }
            else -> error("Select deliver or recover")
        }
        Unit
    }

    @Test fun impossibleReviewedPriceCannotOpenPlayCheckout() = runBlocking {
        assertTrue(app is LicenseTestApplication && app.packageName.endsWith(".phase2test"))
        val store = PlayLicenseStore(app, ledger())
        val quote = LicenseQuote(UnlockPrice.REGULAR, CatalogPrice(null, "fixture", "EUR", -1))
        androidx.test.core.app.ActivityScenario.launch(org.synapseworks.pageharbor.MainActivity::class.java).use { scenario ->
            lateinit var activity: android.app.Activity
            scenario.onActivity { activity = it }
            assertEquals("Offer changed or unavailable. Review the current price.",
                store.checkout(activity, quote, requireNotNull(foundingOffer(app))))
            assertFalse(ledger().owned)
        }
    }

    @Test fun genuineRestoreOnSamsungHasNoConfiguredProduct() = runBlocking {
        assertTrue(app is LicenseTestApplication && app.packageName.endsWith(".phase2test"))
        val store = PlayLicenseStore(app, ledger())
        assertEquals(Delivery.ABSENT, store.restore())
        assertNull(store.quote(UnlockPrice.FOUNDER))
        assertNull(store.quote(UnlockPrice.REGULAR))
    }
}
