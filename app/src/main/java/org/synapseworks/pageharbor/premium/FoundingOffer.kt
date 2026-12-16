package org.synapseworks.pageharbor.premium

import android.content.Context
import androidx.core.content.edit
import org.synapseworks.pageharbor.BuildConfig
import java.time.ZoneId
import java.time.LocalDate

internal interface FoundingHost { val foundingOffer: FoundingOffer? }
@Volatile private var publicOffer: FoundingOffer? = null
internal fun foundingOffer(context: Context): FoundingOffer? {
    val app = context.applicationContext
    if (app is FoundingHost) return app.foundingOffer
    if (BuildConfig.FOUNDING_PREVIEW_START.isEmpty()) return null
    return publicOffer ?: synchronized(FoundingOffer::class.java) {
        publicOffer ?: FoundingOffer(app, FoundingCampaign(LocalDate.parse(BuildConfig.FOUNDING_PREVIEW_START)),
            { LocalDate.now(ZoneId.of("Europe/Dublin")) }, null).also { publicOffer = it }
    }
}

/** Only the isolated pilot supplies a store. Shipping builds have no store or launch date. */
internal enum class PurchaseLookup { OWNED, PENDING, ABSENT, UNAVAILABLE }
internal enum class UnlockResult { UNLOCKED, PENDING, UNAVAILABLE, OFFER_CHANGED }

internal interface PilotStore {
    fun ownsUnlock(): Boolean
    fun confirm(price: UnlockPrice): PurchaseLookup
    fun restore(): PurchaseLookup
}

internal class PreviewRequired : Exception()

internal class FoundingOffer(
    context: Context,
    val campaign: FoundingCampaign,
    private val today: () -> LocalDate,
    private val store: PilotStore?,
    private val verifiedOwner: () -> Boolean = { false },
) {
    val testCheckoutAvailable get() = store != null
    private val prefs = context.getSharedPreferences("founding-library-" + campaign.launch, Context.MODE_PRIVATE)

    @Synchronized private fun observedDay(): Long {
        val day = today().toEpochDay()
        val last = prefs.getLong("lastDay",Long.MIN_VALUE)
        if (day > last) prefs.edit { putLong("lastDay",day) }
        return maxOf(day,last)
    }

    private fun at(day: Long): OfferStage {
        val joined = if (prefs.contains("joined")) LocalDate.ofEpochDay(prefs.getLong("joined",0)) else null
        return campaign.stage(LocalDate.ofEpochDay(day), joined, store?.ownsUnlock() == true || verifiedOwner())
    }

    @Synchronized fun stage() = at(observedDay())

    @Synchronized fun join(): Boolean {
        val day = observedDay()
        if (at(day) != OfferStage.JOIN) return false
        prefs.edit { putLong("joined",day) }
        return true
    }

    @Synchronized fun confirm(shown: UnlockPrice): UnlockResult {
        if (store == null || stage().price != shown) return UnlockResult.OFFER_CHANGED
        return when (store.confirm(shown)) {
            PurchaseLookup.OWNED -> UnlockResult.UNLOCKED
            PurchaseLookup.PENDING -> UnlockResult.PENDING
            PurchaseLookup.UNAVAILABLE -> UnlockResult.UNAVAILABLE
            PurchaseLookup.ABSENT -> UnlockResult.OFFER_CHANGED
        }
    }

    @Synchronized fun restore() = store?.restore() ?: PurchaseLookup.UNAVAILABLE

    fun requireNewWork() {
        when (stage()) {
            OfferStage.UPCOMING, OfferStage.PREVIEW, OfferStage.OWNED -> Unit
            else -> throw PreviewRequired()
        }
    }
}
