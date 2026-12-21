package org.synapseworks.pageharbor.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.synapseworks.pageharbor.document.PdfQuality
import org.synapseworks.pageharbor.privacy.R

@Composable
internal fun PdfQualityDialog(current: PdfQuality, once: Boolean, dismiss: () -> Unit, select: (PdfQuality) -> Unit) {
    AlertDialog(onDismissRequest = dismiss, title = { Text(stringResource(R.string.pdf_quality)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                Text(stringResource(if (once) R.string.pdf_quality_once else R.string.pdf_quality_help))
                PdfQuality.entries.forEach { quality ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .selectable(current == quality, role = Role.RadioButton, onClick = { select(quality) }),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = current == quality, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(quality.label))
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(android.R.string.cancel)) } })
}
