package org.synapseworks.pageharbor.premium

import android.app.Activity
import android.app.Application
import android.os.Bundle
import androidx.activity.compose.LocalActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import org.synapseworks.pageharbor.BuildConfig
import org.synapseworks.pageharbor.MainActivity
import org.synapseworks.pageharbor.ui.theme.RmePrimaryButton
import org.synapseworks.pageharbor.ui.theme.RmeTextButton
import java.security.KeyFactory
import java.security.spec.X509EncodedKeySpec
import java.time.LocalDate
import java.time.ZoneId
import java.util.Base64

internal class LicenseTestApplication : Application(), Application.ActivityLifecycleCallbacks, FoundingHost,
    LicenseTestHost, CatalogPanel, ReadOnlyPurchaseCheck {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var refreshJob: Job? = null
    private val ledger by lazy {
        val key = KeyFactory.getInstance("RSA").generatePublic(
            X509EncodedKeySpec(Base64.getDecoder().decode(BuildConfig.LICENSE_PUBLIC_KEY)))
        VerifiedLibraryPurchase(getSharedPreferences("play-library-unlock", MODE_PRIVATE), packageName, key)
    }
    private val store by lazy { PlayLicenseStore(this, ledger) }
    override val foundingOffer by lazy {
        val campaign = FoundingCampaign(LocalDate.parse(BuildConfig.LICENSE_START))
        FoundingOffer(this, campaign, {
            if (BuildConfig.LICENSE_DAY > 0) campaign.launch.plusDays(BuildConfig.LICENSE_DAY - 1L)
            else LocalDate.now(ZoneId.of("Europe/Dublin"))
        }, null) { ledger.owned }
    }

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(this)
    }
    override fun onActivityResumed(activity: Activity) {
        if (activity is MainActivity && refreshJob?.isActive != true) refreshJob = scope.launch { store.restore() }
    }
    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
    override suspend fun checkStore() = PlayStoreReader(this).checkOwnershipConnection()

    @Composable
    override fun PurchaseActions(stage: OfferStage, refresh: () -> Unit) {
        val activity = LocalActivity.current
        val ui = rememberCoroutineScope()
        val tier = stage.price
        var quote by remember(tier) { mutableStateOf<LicenseQuote?>(null) }
        var review by remember(tier) { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf<String?>(null) }
        Text(if (BuildConfig.LICENSE_DAY > 0) "Play license test · campaign day ${BuildConfig.LICENSE_DAY}"
            else "Play license test")
        if (tier != null && activity != null) {
            val shown = quote
            if (shown == null || !review) {
                RmeTextButton(enabled = !busy, onClick = {
                    busy = true
                    ui.launch {
                        try {
                            quote = store.quote(tier)
                            review = quote != null
                            message = if (quote == null) "This offer is unavailable in Google Play." else null
                        } finally { busy = false }
                    }
                }) { Text("Review Play price") }
            } else {
                Text("One-time unlock · " + shown.price.display)
                Text("Continue only with a license tester account. Cancel in Google Play unless you see a test payment method.")
                RmePrimaryButton(enabled = !busy, onClick = {
                    busy = true
                    ui.launch {
                        try {
                            message = store.checkout(activity, shown, foundingOffer)
                            review = false
                            refresh()
                        } finally { busy = false }
                    }
                }) { Text("Continue to Google Play") }
                RmeTextButton(enabled = !busy, onClick = { review = false }) { Text("Cancel") }
            }
        }
        RmeTextButton(enabled = !busy, onClick = {
            busy = true
            ui.launch {
                try { message = store.restore().message; refresh() } finally { busy = false }
            }
        }) { Text("Restore Play purchase") }
        if (busy) Text("Waiting for Google Play…") else message?.let { Text(it) }
    }
}
