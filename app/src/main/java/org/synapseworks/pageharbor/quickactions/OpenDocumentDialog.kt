package org.synapseworks.pageharbor.quickactions

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.synapseworks.pageharbor.R
import org.synapseworks.pageharbor.ui.theme.RmeTextButton

@Composable
internal fun OpenDocumentDialog(onReturn: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.quick_existing_title)) },
        text = { Text(stringResource(R.string.quick_existing_message)) },
        confirmButton = {
            RmeTextButton(onClick = onReturn) { Text(stringResource(R.string.quick_existing_return)) }
        },
        dismissButton = {
            RmeTextButton(onClick = onCancel) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}
