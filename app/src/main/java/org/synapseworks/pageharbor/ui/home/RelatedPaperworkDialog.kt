package org.synapseworks.pageharbor.ui.home

import org.synapseworks.pageharbor.premium.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.synapseworks.pageharbor.library.LibraryDatabase
import org.synapseworks.pageharbor.library.paperwork.*
import org.synapseworks.pageharbor.ui.theme.*

@Composable
internal fun RelatedPaperworkDialog(id: String, title: String, open: (String,String?) -> Unit, close: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val offer = remember(context) { foundingOffer(context) }
    var offerOpen by remember { mutableStateOf(false) }
    val store = remember(context) { PaperworkStore(LibraryDatabase.get(context),offer) }
    val scope = rememberCoroutineScope()
    var review by remember(id) { mutableStateOf<PaperworkReview?>(null) }
    var error by remember(id) { mutableStateOf<String?>(null) }
    var generation by remember(id) { mutableIntStateOf(0) }
    var saving by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id,generation) {
        try { review = store.review(id) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = "Couldn’t load related documents." }
    }
    fun update(action: suspend () -> Boolean) {
        if (saving) return
        saving = true
        scope.launch {
            try {
                error = if (action()) null else "The match changed or the link limit was reached. Review the results again."
                review = null
                generation++
            } catch (e: CancellationException) { throw e }
            catch (_: PreviewRequired) { offerOpen = true }
            catch (_: Exception) { error = "Couldn’t save this change. Try again." }
            finally { saving = false }
        }
    }
    if (offerOpen && offer != null) {
        FoundingOfferSheet(offer) { offerOpen = false }
        return
    }
    RmeModalBottomSheet(onDismissRequest = close) {
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("Related paperwork", style = MaterialTheme.typography.titleLarge) }
            item { Text(title, style = MaterialTheme.typography.titleMedium) }
            error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            val current = review
            when {
                current == null && error == null -> item { CircularProgressIndicator() }
                current == null -> item { RmeTextButton(onClick = { error = null; generation++ }) { Text("Retry") } }
                else -> {
                    if (current.linked.isNotEmpty()) item { Text("Linked documents", style = MaterialTheme.typography.titleMedium) }
                    items(current.linked, key = { "linked-" + it.id }) { partner ->
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            RmeTextButton(onClick = { close(); open(partner.id,null) }, modifier = Modifier.weight(1f)) { Text(partner.title) }
                            RmeTextButton(enabled = !saving, onClick = {
                                update { store.unlink(id, partner.id); true }
                            }) { Text("Unlink") }
                        }
                    }
                    if (current.suggestions.isEmpty()) item {
                        Text("No new matches on the pages checked. RME looks for English serial, order or invoice labels in saved OCR.")
                    } else item { Text("Possible matches", style = MaterialTheme.typography.titleMedium) }
                    items(current.suggestions, key = { it.otherId }) { match ->
                        OutlinedCard {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(match.otherTitle, style = MaterialTheme.typography.titleMedium)
                                Text("This document · Page ${match.position + 1}")
                                Text(match.line)
                                match.sellerLine?.let { Text(it) }
                                Text("Matching document · Page ${match.otherPosition + 1}")
                                Text(match.otherLine)
                                match.otherSellerLine?.let { Text(it) }
                                RmeTextButton(onClick = { close(); open(match.otherId,match.otherPageId) }) { Text("View matching page") }
                                RmeSecondaryButton(enabled = !saving, onClick = { update { store.confirm(match) } }) { Text("Link documents") }
                            }
                        }
                    }
                }
            }
        }
        RmeTextButton(onClick = close, modifier = Modifier.fillMaxWidth()) { Text("Done") }
    }
}
