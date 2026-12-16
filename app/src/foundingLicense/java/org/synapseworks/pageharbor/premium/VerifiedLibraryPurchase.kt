package org.synapseworks.pageharbor.premium

import android.content.SharedPreferences
import com.android.billingclient.api.Purchase
import java.security.GeneralSecurityException
import java.security.PublicKey
import java.security.Signature
import java.util.Base64
import org.json.JSONException
import org.json.JSONObject

internal enum class Delivery { OWNED, ACK_RETRY, PENDING, ABSENT, UNVERIFIED, UNAVAILABLE }

internal class VerifiedLibraryPurchase(
    private val prefs: SharedPreferences,
    private val packageName: String,
    private val publicKey: PublicKey,
) {
    @Volatile var owned = cachedOwnership()
        private set

    private fun cachedOwnership(): Boolean {
        val data = prefs.getString("receipt", null) ?: return false
        val signature = prefs.getString("signature", null) ?: return false
        return validState(data, signature) == Purchase.PurchaseState.PURCHASED
    }

    private fun validState(data: String, signature: String): Int? {
        return try {
            val verifier = Signature.getInstance("SHA1withRSA") // Play's signed purchase data format.
            verifier.initVerify(publicKey)
            verifier.update(data.toByteArray(Charsets.UTF_8))
            if (!verifier.verify(Base64.getDecoder().decode(signature))) return null
            val purchase = Purchase(data, signature)
            if (purchase.packageName != packageName || purchase.products != listOf(LibraryCatalog.PRODUCT) ||
                purchase.purchaseToken.isBlank() || purchase.quantity != 1) return null
            when (JSONObject(data).getInt("purchaseState")) {
                0 -> Purchase.PurchaseState.PURCHASED
                4 -> Purchase.PurchaseState.PENDING
                else -> null
            }
        } catch (_: GeneralSecurityException) { null }
          catch (_: IllegalArgumentException) { null }
          catch (_: JSONException) { null }
    }

    // The caller serializes complete, successful INAPP snapshots and acknowledgment.
    suspend fun reconcile(purchases: List<Purchase>, acknowledge: suspend (String) -> Boolean): Delivery {
        val matches = purchases.filter { LibraryCatalog.PRODUCT in it.products }
        if (matches.size > 1) return Delivery.UNVERIFIED
        val purchase = matches.singleOrNull()
        val state = purchase?.let { validState(it.originalJson, it.signature) ?: return Delivery.UNVERIFIED }
        if (purchase == null || state == Purchase.PurchaseState.PENDING) {
            if (!prefs.edit().remove("receipt").remove("signature").commit()) return Delivery.UNAVAILABLE
            owned = false
            return if (purchase == null) Delivery.ABSENT else Delivery.PENDING
        }
        if (!prefs.edit().putString("receipt", purchase.originalJson)
                .putString("signature", purchase.signature).commit()) return Delivery.UNAVAILABLE
        owned = true
        // The SDK defaults a missing acknowledgment field to true on older payloads.
        val alreadyAcknowledged = purchase.isAcknowledged && JSONObject(purchase.originalJson).optBoolean("acknowledged", false)
        return if (alreadyAcknowledged || acknowledge(purchase.purchaseToken)) Delivery.OWNED else Delivery.ACK_RETRY
    }
}
