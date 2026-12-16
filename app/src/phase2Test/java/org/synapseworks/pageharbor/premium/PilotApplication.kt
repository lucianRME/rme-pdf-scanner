package org.synapseworks.pageharbor.premium

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import org.synapseworks.pageharbor.BuildConfig
import java.time.LocalDate
import java.time.ZoneId

internal open class PilotApplication : Application(), FoundingHost {
    override val foundingOffer: FoundingOffer? by lazy {
        if (BuildConfig.FOUNDING_PILOT_START.isEmpty() || !packageName.endsWith(".phase2test")) null
        else FoundingOffer(this, FoundingCampaign(LocalDate.parse(BuildConfig.FOUNDING_PILOT_START)), {
            val clock = getSharedPreferences("founding-test-clock",Context.MODE_PRIVATE)
            if (clock.contains("day")) LocalDate.ofEpochDay(clock.getLong("day",0))
            else LocalDate.now(ZoneId.of("Europe/Dublin"))
        }, LocalPilotStore(this))
    }
}

private class LocalPilotStore(context: Context) : PilotStore {
    private val receipts = context.getSharedPreferences("founding-test-receipts",Context.MODE_PRIVATE)
    private val cache = context.getSharedPreferences("founding-test-access",Context.MODE_PRIVATE)
    override fun ownsUnlock() = cache.getBoolean("owned",false)
    override fun confirm(price: UnlockPrice): PurchaseLookup {
        val existing = restore()
        if (existing != PurchaseLookup.ABSENT) return existing
        receipts.edit { putString("unlock", price.name) }
        return restore()
    }

    override fun restore(): PurchaseLookup {
        if (receipts.getBoolean("unavailable", false)) return PurchaseLookup.UNAVAILABLE
        val recordedPrice = receipts.getString("unlock", null)
        val state = when {
            recordedPrice == null -> PurchaseLookup.ABSENT
            UnlockPrice.entries.none { it.name == recordedPrice } -> PurchaseLookup.UNAVAILABLE
            receipts.getBoolean("pending", false) -> PurchaseLookup.PENDING
            else -> PurchaseLookup.OWNED
        }
        if (state != PurchaseLookup.UNAVAILABLE) {
            cache.edit { putBoolean("owned", state == PurchaseLookup.OWNED) }
        }
        return state
    }
}
