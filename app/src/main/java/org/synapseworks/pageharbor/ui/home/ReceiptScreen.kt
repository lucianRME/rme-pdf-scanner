package org.synapseworks.pageharbor.ui.home

import org.synapseworks.pageharbor.ui.theme.RmePrimaryButton
import org.synapseworks.pageharbor.ui.theme.RmeSecondaryButton
import org.synapseworks.pageharbor.ui.theme.RmeTextButton
import org.synapseworks.pageharbor.ui.theme.RmeTextField

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import org.synapseworks.pageharbor.privacy.R as PrivacyR
import androidx.core.content.ContextCompat
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.synapseworks.pageharbor.businesscard.*
import org.synapseworks.pageharbor.receipt.*
import org.synapseworks.pageharbor.document.capture.CameraAccess

@Composable internal fun ReceiptScreen(model: ReceiptViewModel, chooseImage: (String, Long) -> Unit,
    allowCamera: (String, Long) -> Unit, workbook:(()->Unit)?=null, dismiss:()->Unit={model.close()}) {
    val s = model.state ?: return
    val context = LocalContext.current; val lifecycle = LocalLifecycleOwner.current
    var allowed by remember(s.owner, s.epoch) { mutableStateOf(CameraAccess.allowed(context)) }
    var showSource by remember(s.owner, s.epoch) { mutableStateOf(false) }
    var evidenceField by remember(s.owner,s.epoch) { mutableStateOf<ReceiptField?>(null) }
    DisposableEffect(s.owner, s.epoch, lifecycle) {
        var watching = true
        val observer = LifecycleEventObserver { _, event -> if(event == Lifecycle.Event.ON_RESUME) allowed = CameraAccess.allowed(context) }
        lifecycle.lifecycle.addObserver(observer)
        val ops = context.getSystemService(android.app.AppOpsManager::class.java)
        val listener = android.app.AppOpsManager.OnOpChangedListener { op, pkg ->
            if((op == null || op == android.app.AppOpsManager.OPSTR_CAMERA) && (pkg == null || pkg == context.packageName))
                ContextCompat.getMainExecutor(context).execute { if(watching) { allowed = CameraAccess.allowed(context); if(!allowed) model.pause(s.owner, s.epoch) } }
        }
        try { ops?.startWatchingMode(android.app.AppOpsManager.OPSTR_CAMERA, context.packageName, listener) }
        catch(_: SecurityException) { allowed = false; model.pause(s.owner, s.epoch) }
        onDispose { watching = false; lifecycle.lifecycle.removeObserver(observer); runCatching { ops?.stopWatchingMode(listener) } }
    }
    BackHandler { if(s.phase == ReceiptPhase.REVIEW) model.correct() else dismiss() }
    Surface(Modifier.fillMaxSize().testTag("receipt-screen")) {
        if (allowed && (s.phase == ReceiptPhase.CAMERA || s.phase == ReceiptPhase.CAPTURING)) {
            SpecialistCamera(
                tool = "receipt", title = "Scan receipt", shutterLabel = "Capture receipt", manualLabel = "Enter fields manually",
                owner = s.owner, epoch = s.epoch, capturing = s.phase == ReceiptPhase.CAPTURING,
                begin = { model.beginCapture(s.owner, s.epoch) }, captured = model::captured, failed = model::captureFailed,
                unavailable = { model.pause(s.owner, s.epoch) }, chooseImage = { chooseImage(s.owner, s.epoch) },
                manual = model::manual, close = dismiss,
            )
            return@Surface
        }
        LazyColumn(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(12.dp).testTag("receipt-list"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "receipt-item-1") { Text(stringResource(PrivacyR.string.receipt_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() }) }
            item(key = "receipt-item-2") { Text(stringResource(PrivacyR.string.receipt_intro)) }
            if (!allowed && s.phase in setOf(ReceiptPhase.CAMERA, ReceiptPhase.PAUSED)) {
                item(key = "camera-settings") { CameraPermissionSettings() }
            }
            when(s.phase) {
                ReceiptPhase.CAMERA, ReceiptPhase.CAPTURING -> {
                    item(key = "receipt-item-4") { RmePrimaryButton(onClick = { allowCamera(s.owner, s.epoch) }, modifier = Modifier.fillMaxWidth().testTag("receipt-permission")) { Text(stringResource(PrivacyR.string.continuous_allow)) } }
                }
                ReceiptPhase.PAUSED -> item(key = "receipt-item-6") { RmePrimaryButton(onClick = model::reset, modifier = Modifier.fillMaxWidth().testTag("receipt-retry")) { Text(stringResource(PrivacyR.string.continuous_resume)) } }
                ReceiptPhase.PICKER -> item(key = "receipt-item-7") { Text(stringResource(PrivacyR.string.receipt_wait), Modifier.testTag("receipt-waiting")) }
                ReceiptPhase.OCR -> item(key = "receipt-item-8") { Text(stringResource(PrivacyR.string.receipt_reading), Modifier.testTag("receipt-working").semantics { liveRegion = LiveRegionMode.Polite }) }
                ReceiptPhase.EDIT, ReceiptPhase.REVIEW -> {
                    val reviewing = s.phase == ReceiptPhase.REVIEW
                    item(key="formats") {
                        Text(stringResource(PrivacyR.string.receipt_formats))
                    }
                    if(!reviewing) {
                        item(key = "date-rule") {
                            val current = s.rules.dates
                            val label = when (current) {
                                ReceiptDateOrder.AUTO -> PrivacyR.string.receipt_auto
                                ReceiptDateOrder.DMY -> PrivacyR.string.receipt_day_first
                                ReceiptDateOrder.MDY -> PrivacyR.string.receipt_month_first
                            }
                            RmeSecondaryButton(
                                onClick = {
                                    val next = ReceiptDateOrder.entries[(current.ordinal + 1) % ReceiptDateOrder.entries.size]
                                    model.rules(s.owner, s.epoch, s.rules.copy(dates = next))
                                },
                                modifier = Modifier.fillMaxWidth().testTag("receipt-date-rule"),
                            ) { Text(stringResource(PrivacyR.string.receipt_date_order, stringResource(label))) }
                        }
                        item(key = "decimal-rule") {
                            val current = s.rules.decimals
                            val label = when (current) {
                                ReceiptDecimal.AUTO -> PrivacyR.string.receipt_auto
                                ReceiptDecimal.DOT -> PrivacyR.string.receipt_dot
                                ReceiptDecimal.COMMA -> PrivacyR.string.receipt_comma
                            }
                            RmeSecondaryButton(
                                onClick = {
                                    val next = ReceiptDecimal.entries[(current.ordinal + 1) % ReceiptDecimal.entries.size]
                                    model.rules(s.owner, s.epoch, s.rules.copy(decimals = next))
                                },
                                modifier = Modifier.fillMaxWidth().testTag("receipt-decimal-rule"),
                            ) { Text(stringResource(PrivacyR.string.receipt_decimal, stringResource(label))) }
                        }
                    } else item(key="review-heading") { Text(stringResource(PrivacyR.string.receipt_reviewed),Modifier.testTag("receipt-reviewed"),style=MaterialTheme.typography.titleMedium) }
                    for(field in ReceiptField.entries) {
                        val raw = s.draft.values[field].orEmpty()
                        val normalized = ReceiptValues.normalize(field,raw,s.rules)
                        val suggestion = s.extraction?.fields?.get(field)
                        item(key="value-${field.name}") {
                            if(reviewing) Text("${field.label}: ${s.reviewed?.get(field) ?: "Missing / not supplied"}",Modifier.testTag("receipt-reviewed-${field.name.lowercase()}"))
                            else RmeTextField(value=raw,onValueChange={model.edit(s.owner,s.epoch,field,it)},label={Text(field.label)},singleLine=true,
                                modifier=Modifier.fillMaxWidth().testTag("receipt-${field.name.lowercase()}"))
                            Text(if(field in s.draft.corrected) "User corrected — original evidence retained" else suggestion?.status ?: "Missing — enter if known")
                            if(!reviewing && raw.isNotBlank()) Text("Normalized: ${normalized ?: "Uncertain / invalid — correct or clear"}")
                        }
                        val candidates=suggestion?.candidates.orEmpty()
                        if(candidates.isNotEmpty()) {
                            item(key="evidence-button-${field.name}") { RmeTextButton(onClick={ evidenceField=if(evidenceField==field) null else field },modifier=Modifier.testTag("receipt-evidence-${field.name.lowercase()}")) { Text("${field.label} source evidence (${candidates.size})") } }
                            if(evidenceField==field) candidates.forEachIndexed { index,candidate -> item(key="evidence-${field.name}-$index") {
                                Text("Source rows ${candidate.rows.flatMap { it.indices }.joinToString { (it+1).toString() }}: " + cardDisplay(candidate.rows.joinToString("\n") { it.text }))
                                Text("Original: ${cardDisplay(candidate.raw)}; normalized suggestion: ${candidate.normalized ?: "Uncertain"}")
                            } }
                        }
                    }
                    val values = if(reviewing) s.reviewed else s.draft.normalized(s.rules)
                    values?.let { ReceiptValues.warnings(it) }?.forEachIndexed { index,warning -> item(key="warning-$index") { Text(warning,Modifier.testTag("receipt-warning"),color=MaterialTheme.colorScheme.error) } }
                    item(key="source-toggle") { RmeTextButton(onClick={showSource=!showSource},modifier=Modifier.testTag("receipt-source-toggle")) { Text(stringResource(PrivacyR.string.receipt_source)) } }
                    if(showSource) item(key="source") { Text(cardDisplay(s.extraction?.source.orEmpty()),Modifier.testTag("receipt-source")) }
                    if(reviewing) {
                        item(key="review-notice") { Text(stringResource(PrivacyR.string.receipt_notice)) }
                        if(workbook!=null)item(key="workbook"){RmePrimaryButton(onClick=workbook,modifier=Modifier.fillMaxWidth().testTag("receipt-workbook")){Text(stringResource(PrivacyR.string.receipt_export))}}
                        item(key="correct") { RmeSecondaryButton(onClick=model::correct,modifier=Modifier.fillMaxWidth().testTag("receipt-correct")) { Text(stringResource(PrivacyR.string.receipt_edit)) } }
                    } else item(key="review") { RmePrimaryButton(onClick={model.review(s.owner,s.epoch)},modifier=Modifier.fillMaxWidth().testTag("receipt-review")) { Text(stringResource(PrivacyR.string.receipt_review)) } }
                }
            }
            s.problem?.let { problem -> item(key="problem") { Text(problem,Modifier.testTag("receipt-error"),color=MaterialTheme.colorScheme.error) } }
            if(s.phase in setOf(ReceiptPhase.CAMERA,ReceiptPhase.PAUSED)) item(key="manual") { RmeSecondaryButton(onClick=model::manual,modifier=Modifier.fillMaxWidth().testTag("receipt-manual")) { Text(stringResource(PrivacyR.string.receipt_enter)) } }
            if(s.phase !in setOf(ReceiptPhase.CAPTURING,ReceiptPhase.OCR,ReceiptPhase.PICKER)) item(key="image") { RmeSecondaryButton(onClick={chooseImage(s.owner,s.epoch)},modifier=Modifier.fillMaxWidth().testTag("receipt-image")) { Text(stringResource(PrivacyR.string.receipt_choose)) } }
            if(s.phase in setOf(ReceiptPhase.EDIT,ReceiptPhase.REVIEW)) item(key="rescan") { RmeSecondaryButton(onClick=model::reset,modifier=Modifier.fillMaxWidth().testTag("receipt-recapture")) { Text(stringResource(PrivacyR.string.receipt_retake)) } }
            item(key="close") { RmeTextButton(onClick=dismiss,modifier=Modifier.fillMaxWidth().testTag("receipt-close")) { Text(stringResource(PrivacyR.string.receipt_close)) } }
        }
    }
}
