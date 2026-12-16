package org.synapseworks.pageharbor.premium

import android.content.Context
import com.android.billingclient.api.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal class PlayStoreReader(private val context: Context) {
    suspend fun checkOwnershipConnection() = query { client, done ->
        val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        client.queryPurchasesAsync(params) { response, _ ->
            done.complete(if (response.responseCode == BillingClient.BillingResponseCode.OK)
                "Google Play answered the test app’s purchase query. Access is unchanged."
            else unavailable(response.responseCode))
        }
    }

    suspend fun checkPrices() = query { client, done ->
        val product = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(LibraryCatalog.PRODUCT).setProductType(BillingClient.ProductType.INAPP).build()
        val params = QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build()
        client.queryProductDetailsAsync(params) { response, result ->
            if (response.responseCode != BillingClient.BillingResponseCode.OK) {
                done.complete(unavailable(response.responseCode))
                return@queryProductDetailsAsync
            }
            val details = result.productDetailsList.singleOrNull {
                it.productId == LibraryCatalog.PRODUCT && it.productType == BillingClient.ProductType.INAPP
            }
            if (details == null) {
                val missing = result.unfetchedProductList.singleOrNull { it.productId == LibraryCatalog.PRODUCT }
                done.complete(if (missing == null) "Google Play returned no matching product for this app."
                    else "Google Play did not return the premium product for this app (code ${missing.statusCode}).")
                return@queryProductDetailsAsync
            }
            done.complete(LibraryCatalog.summary(details.libraryPrices().map { it.second }))
        }
    }

    private fun unavailable(code: Int) = "Google Play unavailable (code $code). Access is unchanged."

    private suspend fun query(start: (BillingClient, CompletableDeferred<String>) -> Unit): String =
        withContext(Dispatchers.Main.immediate) {
            val done = CompletableDeferred<String>()
            val pending = PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()
            val client = BillingClient.newBuilder(context).setListener { _, _ -> }
                .enablePendingPurchases(pending).build()
            try {
                client.startConnection(object : BillingClientStateListener {
                    override fun onBillingServiceDisconnected() {
                        done.complete("Google Play disconnected. Try again.")
                    }
                    override fun onBillingSetupFinished(setup: BillingResult) {
                        if (done.isCompleted) return
                        if (setup.responseCode != BillingClient.BillingResponseCode.OK) {
                            done.complete(unavailable(setup.responseCode))
                            return
                        }
                        start(client, done)
                    }
                })
                withTimeoutOrNull(15000) { done.await() } ?: "Google Play timed out. Try again."
            } catch (_: SecurityException) {
                "Google Play refused the connection. Access is unchanged."
            } finally {
                done.cancel()
                client.endConnection()
            }
        }
}

internal fun ProductDetails.libraryPrices(): List<Pair<String, CatalogPrice>> =
    oneTimePurchaseOfferDetailsList.orEmpty().mapNotNull { option ->
        val token = option.offerToken
        if (option.purchaseOptionId != LibraryCatalog.BUY || option.rentalDetails != null ||
            option.preorderDetails != null || token.isNullOrBlank()) null
        else token to CatalogPrice(option.offerId, option.formattedPrice, option.priceCurrencyCode, option.priceAmountMicros)
    }
