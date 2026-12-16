package org.synapseworks.pageharbor.handoff

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@RequiresApi(Build.VERSION_CODES.Q)
@Composable
internal fun DesktopHandoffDialog(id: String, onClose: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var outcome by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = onClose, title = { Text("Save desktop snapshot") },
        text = { Text(outcome ?: if (busy) "Preparing snapshot…" else
            "Save an unencrypted copy of this document in Downloads/RME. It includes the PDF preview, original pages and editable document data.") },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                if (outcome != null) onClose() else {
                    busy = true
                    scope.launch {
                        try {
                            val name = DesktopHandoff.save(context, id)
                            outcome = "Saved to Downloads/RME/$name"
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { outcome = "Could not save this snapshot. Check free space and the 16 MiB limit per part." }
                        finally { busy = false }
                    }
                }
            }) { Text(if (outcome == null) "Save" else "Close") }
        }, dismissButton = { if (outcome == null) TextButton(onClick = onClose) { Text("Cancel") } })
}
