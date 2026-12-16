package org.synapseworks.pageharbor.premium

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import org.synapseworks.pageharbor.ui.theme.*
import java.time.format.DateTimeFormatter
import java.util.Locale

internal interface PremiumCatalogHost {
    @Composable fun CatalogAction()
}

internal interface LicenseTestHost {
    @Composable fun PurchaseActions(stage: OfferStage, refresh: () -> Unit)
}

internal interface ReadOnlyPurchaseCheck {
    suspend fun checkStore(): String
}

@Composable
internal fun FoundingOfferSheet(offer: FoundingOffer, close: () -> Unit) {
    val licenseHost = LocalContext.current.applicationContext as? LicenseTestHost
    val storeCheck = LocalContext.current.applicationContext as? ReadOnlyPurchaseCheck
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var storeMessage by remember { mutableStateOf<String?>(null) }
    val dates = offer.campaign
    val format = remember { DateTimeFormatter.ofPattern("d MMM yyyy",Locale.ENGLISH) }
    var stage by remember(offer) { mutableStateOf(offer.stage()) }
    var confirm by remember { mutableStateOf<UnlockPrice?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(offer) {
        while (true) {
            stage = offer.stage()
            if (confirm != null && confirm != stage.price) confirm = null
            delay(15000)
        }
    }
    RmeModalBottomSheet(onDismissRequest = close) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=20.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text("Founding premium",style=MaterialTheme.typography.titleLarge)
            if (offer.testCheckoutAvailable) Text("Local test offer · No payment will be taken.",style=MaterialTheme.typography.labelLarge)
            when (stage) {
                OfferStage.UPCOMING -> Text("Enrollment opens " + dates.launch.format(format) + ".")
                OfferStage.JOIN -> {
                    Text("Try related paperwork, new reminders and document packets for free.")
                    Text("Join by " + dates.joinEnd.format(format) + ". Free access ends " + dates.previewEnd.format(format) + " (Ireland time). No automatic charge.")
                    if (licenseHost != null) Text("The founder offer runs from " + dates.discountStart.format(format) + " through " + dates.discountEnd.format(format) + ". Review the local price in Google Play before buying.")
                    else Text("Founders can unlock these tools once for €9.99 from " + dates.discountStart.format(format) + " through " + dates.discountEnd.format(format) + ". The regular price after that is €14.99.")
                    RmePrimaryButton(onClick = {
                        val joined = offer.join()
                        stage = offer.stage()
                        message = if (joined) null else "The enrollment window changed."
                    }) { Text("Join free preview") }
                }
                OfferStage.PREVIEW -> {
                    Text("Free preview active",style=MaterialTheme.typography.titleMedium)
                    Text("Available through " + dates.previewEnd.format(format) + " (Ireland time).")
                    if (licenseHost != null) Text("Your founder offer starts " + dates.discountStart.format(format) + " and ends " + dates.discountEnd.format(format) + ".")
                    else Text("Your one-time founder price is €9.99 from " + dates.discountStart.format(format) + " through " + dates.discountEnd.format(format) + ".")
                }
                OfferStage.ENROLLMENT_CLOSED -> Text("Preview enrollment has closed. The regular one-time offer opens " + dates.discountEnd.plusDays(1).format(format) + ".")
                OfferStage.OWNED -> Text(if (licenseHost == null) "Premium unlocked on this test installation." else "Library Premium unlocked",style=MaterialTheme.typography.titleMedium)
                OfferStage.FOUNDER, OfferStage.REGULAR -> {
                    val price = requireNotNull(stage.price)
                    Text(if (price == UnlockPrice.FOUNDER) "Founder discount" else "Regular offer",style=MaterialTheme.typography.titleMedium)
                    if (licenseHost == null) Text(if (price == UnlockPrice.FOUNDER) "€9.99 once through " + dates.discountEnd.format(format) + " (Ireland time). Regular price €14.99."
                        else "€14.99 once for premium library tools.")
                    if (licenseHost == null && !offer.testCheckoutAvailable) Text("Purchases are not available yet.")
                    else if (offer.testCheckoutAvailable && confirm == price) {
                        Text("Confirm the simulated one-time unlock for " + price.label + "?")
                        RmePrimaryButton(onClick = {
                            val result = offer.confirm(price)
                            confirm = null
                            stage = offer.stage()
                            message = when (result) {
                                UnlockResult.UNLOCKED -> null
                                UnlockResult.PENDING -> "Test purchase pending. Check again after it completes."
                                UnlockResult.UNAVAILABLE -> "Couldn’t check purchases. Try again later."
                                UnlockResult.OFFER_CHANGED -> "The offer changed. Review the current price."
                            }
                        }) { Text("Confirm test unlock") }
                        RmeTextButton(onClick = { confirm = null }) { Text("Cancel") }
                    } else if (offer.testCheckoutAvailable) RmePrimaryButton(onClick = { confirm = price; message = null }) { Text("Test unlock · " + price.label) }
                }
            }
            Text("Your documents, saved reminders and packet drafts stay accessible. You can still edit a reminder and export an existing packet.")
            licenseHost?.PurchaseActions(stage) { stage = offer.stage() }
            message?.let { Text(it) }
            if (offer.testCheckoutAvailable && confirm == null) RmeTextButton(onClick = {
                val restored = offer.restore()
                stage = offer.stage()
                message = when (restored) {
                    PurchaseLookup.OWNED -> "Test unlock restored."
                    PurchaseLookup.PENDING -> "Test purchase pending. Check again after it completes."
                    PurchaseLookup.ABSENT -> "No test purchase to restore."
                    PurchaseLookup.UNAVAILABLE -> "Couldn’t check purchases. Try again later."
                }
            }) { Text("Restore test purchase") }
            if (storeCheck != null) {
                RmeTextButton(enabled = !checking, onClick = {
                    checking = true
                    storeMessage = null
                    scope.launch {
                        try { storeMessage = storeCheck.checkStore() } finally { checking = false }
                    }
                }) { Text(if (checking) "Checking Google Play…" else "Check Google Play connection") }
                storeMessage?.let { Text(it) }
            }
            RmeTextButton(onClick = close) { Text("Done") }
        }
    }
}
