package org.synapseworks.pageharbor.premium

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class LicenseQuote(val tier: UnlockPrice, val price: CatalogPrice)
private data class PlayChoice(val quote: LicenseQuote, val params: BillingFlowParams.ProductDetailsParams)
private class StoreUnavailable : Exception()
private data class PlayUpdate(val code: Int, val purchases: List<Purchase> = emptyList())

internal class PlayLicenseStore(private val app: Context, private val ledger: VerifiedLibraryPurchase) {
    private val lock = Mutex()

    private suspend fun <T> connected(
        timeout: Long = 15000,
        action: suspend (BillingClient, CompletableDeferred<PlayUpdate>) -> T,
    ): T? = withContext(Dispatchers.Main.immediate) {
        val ready = CompletableDeferred<Boolean>()
        val finished = CompletableDeferred<PlayUpdate>()
        val pending = PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()
        val client = BillingClient.newBuilder(app).enablePendingPurchases(pending)
            .setListener { result, purchases ->
                if (result.responseCode != BillingClient.BillingResponseCode.OK || purchases.isNullOrEmpty() ||
                    purchases.any { LibraryCatalog.PRODUCT in it.products }) {
                    finished.complete(PlayUpdate(result.responseCode, purchases.orEmpty()))
                }
            }.build()
        try {
            withTimeoutOrNull(timeout) {
                client.startConnection(object : BillingClientStateListener {
                    override fun onBillingSetupFinished(result: BillingResult) {
                        ready.complete(result.responseCode == BillingClient.BillingResponseCode.OK)
                    }
                    override fun onBillingServiceDisconnected() {
                        ready.complete(false)
                        finished.complete(PlayUpdate(BillingClient.BillingResponseCode.SERVICE_DISCONNECTED))
                    }
                })
                if (withTimeoutOrNull(15000) { ready.await() } == true) action(client, finished) else null
            }
        } catch (_: StoreUnavailable) { null }
          catch (_: SecurityException) { null }
        finally { client.endConnection() }
    }

    private suspend fun reconcile(client: BillingClient): Delivery {
        val snapshot = CompletableDeferred<List<Purchase>>()
        val query = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        client.queryPurchasesAsync(query) { response, purchases ->
            if (response.responseCode == BillingClient.BillingResponseCode.OK) snapshot.complete(purchases)
            else snapshot.completeExceptionally(StoreUnavailable())
        }
        return deliver(client, snapshot.await())
    }

    private suspend fun deliver(client: BillingClient, purchases: List<Purchase>): Delivery =
        withContext(Dispatchers.IO) {
            ledger.reconcile(purchases) { token ->
                withContext(Dispatchers.Main.immediate) {
                    val acknowledged = CompletableDeferred<Boolean>()
                    client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(token).build()) {
                        acknowledged.complete(it.responseCode == BillingClient.BillingResponseCode.OK)
                    }
                    withTimeoutOrNull(5000) { acknowledged.await() } ?: false
                }
            }
        }

    suspend fun restore(): Delivery = lock.withLock {
        connected { client, _ -> reconcile(client) } ?: Delivery.UNAVAILABLE
    }

    private suspend fun choice(client: BillingClient, tier: UnlockPrice): PlayChoice? {
        val response = CompletableDeferred<ProductDetails?>()
        val item = QueryProductDetailsParams.Product.newBuilder().setProductId(LibraryCatalog.PRODUCT)
            .setProductType(BillingClient.ProductType.INAPP).build()
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(listOf(item)).build()) { status, result ->
            if (status.responseCode != BillingClient.BillingResponseCode.OK) response.completeExceptionally(StoreUnavailable())
            else response.complete(result.productDetailsList.singleOrNull {
                it.productId == LibraryCatalog.PRODUCT && it.productType == BillingClient.ProductType.INAPP
            })
        }
        val details = response.await() ?: return null
        val options = details.libraryPrices()
        val price = LibraryCatalog.select(options.map { it.second }, tier) ?: return null
        val token = options.single { it.second == price }.first
        val params = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details)
            .setOfferToken(token).build()
        return PlayChoice(LicenseQuote(tier, price), params)
    }

    suspend fun quote(tier: UnlockPrice): LicenseQuote? = connected { client, _ -> choice(client, tier)?.quote }

    suspend fun checkout(activity: Activity, reviewed: LicenseQuote, offer: FoundingOffer): String = lock.withLock {
        connected(180000) { client, finished ->
            val before = withTimeoutOrNull(15000) { reconcile(client) } ?: Delivery.UNAVAILABLE
            if (before != Delivery.ABSENT) return@connected before.message
            val current = withTimeoutOrNull(15000) { choice(client, reviewed.tier) }
            if (current == null || current.quote != reviewed || offer.stage().price != reviewed.tier ||
                activity.isFinishing || activity.isDestroyed) {
                return@connected "Offer changed or unavailable. Review the current price."
            }
            val flow = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(current.params)).build()
            val launched = client.launchBillingFlow(activity, flow).responseCode
            val result = if (launched == BillingClient.BillingResponseCode.OK) finished.await() else PlayUpdate(launched)
            when (result.code) {
                BillingClient.BillingResponseCode.USER_CANCELED -> "Checkout canceled."
                BillingClient.BillingResponseCode.OK -> {
                    val delivered = if (result.purchases.any { LibraryCatalog.PRODUCT in it.products })
                        deliver(client, result.purchases)
                    else withTimeoutOrNull(15000) { reconcile(client) }
                    if (delivered == null || delivered == Delivery.ABSENT)
                        "Waiting for Google Play to confirm. Use Restore to check again."
                    else delivered.message
                }
                BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED ->
                    (withTimeoutOrNull(15000) { reconcile(client) } ?: Delivery.UNAVAILABLE).message
                else -> "Google Play couldn’t finish checkout. Use Restore to check your purchase."
            }
        } ?: "Google Play is unavailable. Use Restore to check your purchase."
    }
}

internal val Delivery.message get() = when (this) {
    Delivery.OWNED -> "Library Premium restored."
    Delivery.ACK_RETRY -> "Premium unlocked. Reopen RME or tap Restore to finish confirmation with Google Play."
    Delivery.PENDING -> "Payment pending. Check again after Google Play completes it."
    Delivery.ABSENT -> "No Library Premium purchase found for this Play account."
    Delivery.UNVERIFIED -> "Couldn’t verify the purchase. Access is unchanged."
    Delivery.UNAVAILABLE -> "Google Play is unavailable. Try Restore again."
}
