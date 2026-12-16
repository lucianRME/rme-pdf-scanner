package org.synapseworks.pageharbor.ui.home

import org.synapseworks.pageharbor.privacy.R as PrivacyR
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.compose.ui.res.stringResource
import android.content.SharedPreferences
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import org.synapseworks.pageharbor.*

internal val LocalFiling = compositionLocalOf { FilingOverview() }

@Composable
internal fun FilingStatus(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var revision by remember { mutableIntStateOf(0) }
    var overview by remember { mutableStateOf(FilingOverview()) }
    DisposableEffect(context) {
        val receipts = ScannerFiling.prefs(context)
        val copies = context.getSharedPreferences("scan-sync-copies", Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> revision++ }
        receipts.registerOnSharedPreferenceChangeListener(listener)
        copies.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            receipts.unregisterOnSharedPreferenceChangeListener(listener)
            copies.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    LaunchedEffect(owner, revision) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            do {
                overview = withContext(Dispatchers.IO) { ScannerFiling.overview(context) }
                if (overview.pending == 0) break
                delay(5000)
            } while (isActive)
        }
    }
    CompositionLocalProvider(LocalFiling provides overview, content = content)
}

@Composable
internal fun AutomaticFilingDialog(close: () -> Unit, scan: () -> Unit, openSync: (String) -> Unit) {
    val context = LocalContext.current
    val status = LocalFiling.current
    var tree by remember { mutableStateOf(ScanSyncCopies.folder(context)) }
    var linked by remember { mutableStateOf(ScanSyncCopies.linkedFolder(context) != null) }
    var pending by remember { mutableStateOf<Uri?>(null) }
    var error by remember { mutableStateOf(false) }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        pending = uri?.takeIf { ScanSyncCopies.candidateFolder(it) != null }
        error = uri != null && pending == null
    }
    val candidate = pending?.let(ScanSyncCopies::candidateFolder)
    val trusted = SyncCompanion.trusted(context)
    AlertDialog(onDismissRequest = close, title = { Text(stringResource(PrivacyR.string.more_sync_title)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (Build.VERSION.SDK_INT < 29) {
                Text(stringResource(PrivacyR.string.filing_older))
            } else {
                Text(stringResource(when {
                    tree != null -> PrivacyR.string.filing_on
                    candidate != null -> PrivacyR.string.filing_review
                    else -> PrivacyR.string.filing_off
                }), style = MaterialTheme.typography.titleMedium)
                (tree ?: candidate)?.let { Text(stringResource(PrivacyR.string.filing_path, it)) }
                Text(stringResource(PrivacyR.string.filing_scope))
                Text(stringResource(PrivacyR.string.filing_risk), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(PrivacyR.string.filing_retention))
                Text(stringResource(PrivacyR.string.filing_prior))
                if (tree == null) {
                    pending?.let { uri ->
                        Button(onClick = {
                            error = !ScanSyncCopies.enableAfterConsent(context, uri)
                            tree = ScanSyncCopies.folder(context)
                            pending = null
                        }) { Text(stringResource(PrivacyR.string.filing_enable)) }
                    }
                    OutlinedButton(onClick = {
                        choose.launch(DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Download"))
                    }) { Text(stringResource(if (pending == null) PrivacyR.string.filing_choose else PrivacyR.string.filing_change)) }
                    if (error) Text(stringResource(PrivacyR.string.sync_scan_copy_destination), color = MaterialTheme.colorScheme.error)
                } else {
                    OutlinedButton(onClick = {
                        ScanSyncCopies.disable(context)
                        tree = null
                        linked = false
                    }) { Text(stringResource(PrivacyR.string.filing_disable)) }
                }
            }
            HorizontalDivider()
            Text(stringResource(PrivacyR.string.filing_computer), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(PrivacyR.string.filing_separate))
            if (trusted) {
                val path = tree
                if (path != null && !linked) {
                    Text(stringResource(PrivacyR.string.filing_link_help))
                    Button(onClick = {
                        linked = ScanSyncCopies.linkAfterConsent(context, path)
                        if (linked) openSync("filing")
                    }) { Text(stringResource(PrivacyR.string.filing_link)) }
                }
                if (path != null && (!linked || status.state == "unconfigured")) {
                    Text(stringResource(PrivacyR.string.filing_guide))
                    var help by rememberSaveable { mutableStateOf(false) }
                    TextButton(onClick = { help = !help }) { Text(stringResource(PrivacyR.string.filing_desktop)) }
                    if (help) Text(stringResource(PrivacyR.string.filing_install))
                } else if (linked) {
                    DeliveryStatus(status, scan)
                }
                OutlinedButton(onClick = { openSync("filing") }) { Text(stringResource(PrivacyR.string.filing_manage)) }
                TextButton(onClick = { openSync("home") }) { Text(stringResource(PrivacyR.string.filing_once)) }
                TextButton(onClick = { openSync("history") }) { Text(stringResource(PrivacyR.string.filing_history)) }
            } else {
                Text(stringResource(PrivacyR.string.filing_install_phone))
            }
            if (linked) TextButton(onClick = {
                ScanSyncCopies.unlink(context)
                linked = false
            }) { Text(stringResource(PrivacyR.string.filing_unlink)) }
        }
    }, confirmButton = { TextButton(onClick = close) { Text(stringResource(PrivacyR.string.filing_close)) } })
}

@Composable
private fun DeliveryStatus(status: FilingOverview, scan: () -> Unit) {
    Text(stringResource(when (status.state) {
        "paused" -> PrivacyR.string.filing_paused
        "foreground" -> PrivacyR.string.filing_foreground
        "needs_folder" -> PrivacyR.string.filing_restore
        "ready" -> PrivacyR.string.filing_ready
        else -> PrivacyR.string.filing_unknown
    }))
    if (status.device != null) Text(listOfNotNull(status.device, status.folder).joinToString(" / "))
    if (status.state in setOf("ready", "paused", "foreground", "needs_folder")) {
        Text(stringResource(PrivacyR.string.filing_count, status.pending, status.confirmed))
        if (status.confirmed == 0 && status.pending == 0) {
            Text(stringResource(PrivacyR.string.filing_first))
            Button(onClick = scan) { Text(stringResource(PrivacyR.string.filing_scan)) }
        }
    }
}
