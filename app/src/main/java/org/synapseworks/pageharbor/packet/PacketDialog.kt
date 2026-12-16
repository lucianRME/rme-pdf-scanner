package org.synapseworks.pageharbor.packet

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import org.synapseworks.pageharbor.premium.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.synapseworks.pageharbor.ui.home.*
import org.synapseworks.pageharbor.ui.targetsize.renderPreparedPage
import org.synapseworks.pageharbor.ui.theme.*

@Composable
internal fun PacketDialog(unlocked: () -> Boolean, close: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val offer = remember(context) { foundingOffer(context) }
    var offerOpen by remember { mutableStateOf(false) }
    val packets = remember(context) { DocumentPackets(context) }
    val draft = remember(context) { PacketDraft(context) }
    val docs by packets.documents.collectAsState(initial = emptyList())
    var refs by remember { mutableStateOf(draft.read()) }
    var picking by remember { mutableStateOf(refs.isEmpty()) }
    var document by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var prepared by remember { mutableStateOf<PreparedPacket?>(null) }
    var current by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<PreparedPacket?>(null) }
    val scope = rememberCoroutineScope()
    fun edit(next: List<PacketRef>) {
        try {
            draft.write(next)
            refs = next
            message = null
        } catch (_: PreviewRequired) { offerOpen = true }
    }
    fun dropPreview() { prepared?.file?.delete(); prepared = null; current = 0 }
    DisposableEffect(Unit) { onDispose { prepared?.file?.delete() } }
    val createPdf = remember {
        object : ActivityResultContracts.CreateDocument("application/pdf") {
            override fun createIntent(context: android.content.Context, input: String): android.content.Intent =
                super.createIntent(context,input).putExtra(android.content.Intent.EXTRA_LOCAL_ONLY,true)
        }
    }
    val launcher = rememberLauncherForActivityResult(createPdf) { uri ->
        val captured = pending
        pending = null
        if (uri == null || captured == null || captured !== prepared || !unlocked()) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            try {
                packets.save(captured,uri) { unlocked() && prepared === captured }
                dropPreview()
                message = "Packet PDF saved."
            } catch (e: CancellationException) { throw e }
            catch (_: PacketDestinationUnavailable) { message = "Choose a new, empty PDF file." }
            catch (_: Exception) { message = "Couldn’t save and verify the PDF. Your packet is still here." }
            finally { busy = false }
        }
    }
    fun review() {
        if (refs.isEmpty() || busy) return
        busy = true
        message = null
        scope.launch {
            try { prepared = packets.prepare(refs); current = 0 }
            catch (e: CancellationException) { throw e }
            catch (_: PacketChanged) { message = "A selected document changed or was removed. Remove its pages and add them again." }
            catch (_: Exception) { message = "Couldn’t prepare this PDF. Check the selected pages and available storage." }
            finally { busy = false }
        }
    }

    if (offerOpen && offer != null) {
        FoundingOfferSheet(offer) { offerOpen = false }
        return
    }
    RmeModalBottomSheet(onDismissRequest = close) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Document packet",style = MaterialTheme.typography.titleLarge)
            message?.let { Text(it) }
            val pdf = prepared
            val docId = document
            when {
                pdf != null -> {
                    val ref = refs[current]
                    Text("Packet page " + (current + 1) + " of " + refs.size + " · " +
                        (docs.find { it.id == ref.documentId }?.title ?: "Saved document") + " · Page " + (ref.position + 1))
                    val preview by key(pdf,current) { rememberManagedDocumentPreview(requestKey = pdf.file to current,
                        decode = { renderPreparedPage(pdf.file,current) }) }
                    Box(Modifier.fillMaxWidth().weight(1f,fill=false).height(320.dp),contentAlignment=Alignment.Center) {
                        when (val result = preview) {
                            is ManagedDocumentPreviewState.Ready -> Image(result.owner.bitmap.asImageBitmap(),"Packet PDF preview",Modifier.fillMaxSize())
                            ManagedDocumentPreviewState.Loading -> CircularProgressIndicator()
                            ManagedDocumentPreviewState.Unavailable -> Text("Preview unavailable")
                        }
                    }
                    Row {
                        RmeTextButton(enabled = current > 0 && !busy,onClick = { current-- }) { Text("Previous") }
                        RmeTextButton(enabled = current < refs.lastIndex && !busy,onClick = { current++ }) { Text("Next") }
                    }
                    RmePrimaryButton(enabled = !busy && pending == null && preview is ManagedDocumentPreviewState.Ready,onClick = {
                        pending = pdf
                        try { launcher.launch(pdf.name) } catch (_: Exception) { pending = null; message = "Couldn’t open the file picker." }
                    }) { Text("Save separate PDF") }
                    RmeTextButton(enabled = !busy,onClick = { dropPreview(); message = null }) { Text("Edit packet") }
                }
                picking -> {
                    if (docId == null) {
                        Text("Choose a saved document")
                        RmeTextField(query,{ query = it },singleLine=true,label={ Text("Find document") },modifier=Modifier.fillMaxWidth())
                        val matches = docs.filter { it.title.contains(query,ignoreCase=true) }
                        LazyColumn(Modifier.weight(1f,fill=false)) {
                            if (matches.isEmpty()) item { Text(if (query.isBlank()) "No saved documents yet." else "No matching documents.") }
                            items(matches,key={ it.id }) { doc ->
                                RmeTextButton(onClick={ document = doc.id }) { Text(doc.title + " · " + doc.pageCount + if (doc.pageCount == 1) " page" else " pages") }
                            }
                        }
                    } else key(docId) {
                        val sourceTitle = docs.find { it.id == docId }?.title ?: "Saved document"
                        Text(sourceTitle,style=MaterialTheme.typography.titleMedium)
                        var options by remember { mutableStateOf<List<PacketOption>?>(null) }
                        LaunchedEffect(docId) {
                            try { options = packets.options(docId) }
                            catch (e: CancellationException) { throw e }
                            catch (_: Exception) { options = emptyList() }
                        }
                        LazyColumn(Modifier.weight(1f,fill=false)) {
                            if (options?.isEmpty()==true) item { Text("No saved pages available.") }
                            items(options.orEmpty(),key={ it.pageId }) { page ->
                                val selected = refs.any { it.pageId == page.pageId }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    LibraryThumbnail(Modifier.size(68.dp),packets.library.thumbnailUri(page.relativePath),"Page " + (page.position+1))
                                    RmeTextButton(onClick = {
                                        edit(if (selected) refs.filterNot { it.pageId == page.pageId } else refs + page.ref())
                                    }) { Text((if (selected) "Remove page " else "Add page ") + (page.position+1)) }
                                }
                            }
                        }
                        RmeTextButton(onClick = { document = null }) { Text("Choose another document") }
                    }
                    RmePrimaryButton(enabled = refs.isNotEmpty(),onClick = { picking = false; document = null }) {
                        Text("Arrange packet (" + refs.size + ")")
                    }
                }
                else -> {
                    Text("Pages appear in this order. The PDF keeps their visible appearance without a searchable text layer.")
                    LazyColumn(Modifier.weight(1f,fill=false)) {
                        itemsIndexed(refs,key={ _,ref -> ref.pageId }) { index,ref ->
                            Text((index+1).toString() + ". " + (docs.find { it.id == ref.documentId }?.title ?: "Unavailable document") +
                                " · Page " + (ref.position+1),style=MaterialTheme.typography.titleMedium)
                            Row {
                                RmeTextButton(modifier=Modifier.semantics { contentDescription = "Up packet page " + (index+1) },enabled = !busy && index > 0,onClick={
                                    edit(refs.toMutableList().apply { add(index-1,removeAt(index)) })
                                }) { Text("Up") }
                                RmeTextButton(modifier=Modifier.semantics { contentDescription = "Down packet page " + (index+1) },enabled = !busy && index < refs.lastIndex,onClick={
                                    edit(refs.toMutableList().apply { add(index+1,removeAt(index)) })
                                }) { Text("Down") }
                                RmeTextButton(modifier=Modifier.semantics { contentDescription = "Remove packet page " + (index+1) },enabled = !busy,onClick={ edit(refs - ref) }) { Text("Remove") }
                            }
                        }
                    }
                    RmeSecondaryButton(enabled = !busy,onClick={ picking = true; document = null; query = "" }) { Text("Add pages") }
                    RmePrimaryButton(enabled = !busy && refs.isNotEmpty(),onClick=::review) { Text(if (busy) "Preparing…" else "Review PDF") }
                }
            }
            RmeTextButton(onClick=close) { Text("Close") }
        }
    }
}
