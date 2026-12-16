package org.synapseworks.pageharbor.document.recovery

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.synapseworks.pageharbor.R

@Composable
internal fun DraftRecoveryDialog(prompt: DraftPrompt, onResume: () -> Unit, onDiscard: () -> Unit) {
    val message = when (prompt) {
        DraftPrompt.CHECKING -> R.string.draft_work_check
        DraftPrompt.READING -> R.string.draft_work_open
        DraftPrompt.REMOVING -> R.string.draft_work_remove
        DraftPrompt.OFFER -> R.string.draft_offer_text
        DraftPrompt.UNREADABLE -> R.string.draft_read_failed
        DraftPrompt.REMOVE_FAILED -> R.string.draft_remove_failed
        DraftPrompt.NONE -> return
    }
    val canResume = prompt == DraftPrompt.OFFER || prompt == DraftPrompt.UNREADABLE
    AlertDialog(
        onDismissRequest = {},
        title = if (prompt == DraftPrompt.OFFER) ({ Text(stringResource(R.string.draft_offer_title)) }) else null,
        text = { Text(stringResource(message)) },
        confirmButton = {
            if (canResume) TextButton(onClick = onResume) {
                Text(stringResource(if (prompt == DraftPrompt.OFFER) R.string.draft_resume else R.string.draft_retry))
            }
            if (prompt == DraftPrompt.REMOVE_FAILED) TextButton(onClick = onDiscard) { Text(stringResource(R.string.draft_retry)) }
        },
        dismissButton = {
            if (canResume) TextButton(onClick = onDiscard) { Text(stringResource(R.string.draft_discard)) }
        },
    )
}
