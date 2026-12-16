package org.synapseworks.pageharbor.support

import android.app.LocaleManager
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import org.synapseworks.pageharbor.donations.R
import org.synapseworks.pageharbor.ui.copyPlainTextToClipboard
import org.synapseworks.pageharbor.ui.theme.PageHarborLayout
import org.synapseworks.pageharbor.ui.theme.PageHarborSpacing
import org.synapseworks.pageharbor.ui.theme.RmeIconButton
import org.synapseworks.pageharbor.ui.theme.RmeTextButton
import org.synapseworks.pageharbor.ui.theme.rmeColors

@Composable
internal fun DonationChooser(onDismiss: () -> Unit, openLink: (String) -> Boolean) {
    val context = LocalContext.current
    val configuredLocale = LocalConfiguration.current.locales[0]
    val appLocale = if (Build.VERSION.SDK_INT >= 33) {
        context.getSystemService(LocaleManager::class.java)?.applicationLocales?.get(0)
    } else null
    val website = donationPage(appLocale ?: configuredLocale)
    var failedLink by rememberSaveable { mutableStateOf<String?>(null) }
    fun open(url: String) {
        if (!openLink(url)) failedLink = url
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.widthIn(max = PageHarborLayout.homeContentMaxWidth).fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(PageHarborSpacing.extraLarge),
                verticalArrangement = Arrangement.spacedBy(PageHarborSpacing.medium),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.donation_title),
                        modifier = Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    RmeIconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, stringResource(R.string.donation_close))
                    }
                }
                Text(
                    stringResource(R.string.donation_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.rmeColors.surfaceLow) {
                    Column {
                        DonationProvider.entries.forEachIndexed { index, provider ->
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .clickable(role = Role.Button) { open(provider.url) }
                                    .heightIn(min = PageHarborLayout.minimumTouchTarget)
                                    .padding(horizontal = PageHarborSpacing.large, vertical = PageHarborSpacing.medium),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(PageHarborSpacing.medium),
                            ) {
                                Text(stringResource(provider.label), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = MaterialTheme.rmeColors.iconSecondary)
                            }
                            if (index < DonationProvider.entries.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
                RmeTextButton(onClick = { open(website) }) { Text(stringResource(R.string.donation_website)) }
            }
        }
    }

    failedLink?.let { url ->
        AlertDialog(
            onDismissRequest = { failedLink = null },
            text = { Text(stringResource(R.string.donate_no_browser)) },
            confirmButton = {
                RmeTextButton(onClick = {
                    if (copyPlainTextToClipboard(context, context.getString(R.string.donation_copy), url)) failedLink = null
                }) { Text(stringResource(R.string.donation_copy)) }
            },
            dismissButton = {
                RmeTextButton(onClick = { failedLink = null }) { Text(stringResource(R.string.donation_close)) }
            },
        )
    }
}
