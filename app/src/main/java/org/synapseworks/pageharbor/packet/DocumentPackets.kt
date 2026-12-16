package org.synapseworks.pageharbor.packet

import androidx.core.content.edit
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.system.Os
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.synapseworks.pageharbor.document.*
import org.synapseworks.pageharbor.document.session.DocumentSession
import org.synapseworks.pageharbor.document.session.toAndroidUri
import org.synapseworks.pageharbor.library.*
import org.synapseworks.pageharbor.workflow.*

internal data class PacketOption(val documentId: String, val pageId: String, val position: Int,
    val revision: Long, val relativePath: String)
internal data class PacketRef(val documentId: String, val pageId: String, val position: Int, val revision: Long)
internal fun PacketOption.ref() = PacketRef(documentId,pageId,position,revision)

internal class PacketDraft(context: Context) {
    private val offer = org.synapseworks.pageharbor.premium.foundingOffer(context)
    private val prefs = context.getSharedPreferences("document-packet-draft", Context.MODE_PRIVATE)
    fun read(): List<PacketRef> {
        val array = JSONArray(prefs.getString("pages", "[]"))
        return List(array.length()) { i ->
            val row = array.getJSONArray(i)
            PacketRef(row.getString(0),row.getString(1),row.getInt(2),row.getLong(3))
        }
    }
    fun write(pages: List<PacketRef>) {
        if (offer != null && pages.isNotEmpty() && !read().toSet().containsAll(pages)) offer.requireNewWork()
        val array = JSONArray()
        pages.forEach { array.put(JSONArray().put(it.documentId).put(it.pageId).put(it.position).put(it.revision)) }
        prefs.edit { putString("pages",array.toString()) }
    }
}

internal data class PreparedPacket(val file: File, val guards: List<WorkflowSourceGuard>, val name: String)
internal class PacketChanged : Exception()
internal class PacketDestinationUnavailable : Exception()

internal class DocumentPackets(private val context: Context) {
    private val dao = LibraryDatabase.get(context).libraryDao()
    val library = LibraryRepository(context)
    val documents = library.observeDocuments(null,LibrarySortOrder.MODIFIED_DESC)
    suspend fun options(documentId: String) = dao.packetOptions(documentId)

    suspend fun prepare(refs: List<PacketRef>): PreparedPacket {
        require(refs.isNotEmpty() && refs.distinctBy { it.pageId }.size == refs.size)
        var temporary: File? = null
        try {
            return withContext(Dispatchers.IO) {
                LibraryOperationCoordinator.gate.withStableSnapshot {
                    val lookup = refs.groupBy { it.documentId }.flatMap { (id, selected) ->
                        val current = options(id).mapTo(mutableSetOf()) { it.ref() }
                        if (!current.containsAll(selected)) throw PacketChanged()
                        val opened = library.openDocument(id) as? LibraryResult.Success ?: throw PacketChanged()
                        val wanted = selected.mapTo(mutableSetOf()) { it.pageId }
                        opened.value.session.pages.filter { it.persistentId in wanted }
                    }.associateBy { it.persistentId }
                    val ordered = refs.map { lookup[it.pageId] ?: throw PacketChanged() }
                    val plan = normalPdfExportPlan(DocumentSession(pages = ordered)) as NormalPdfExportPlan.RecomposeFromPages
                    val guards = ordered.distinctBy { it.source.reference }.map { workflowSourceGuard(context,it.source.toAndroidUri()) }
                    val pdf = recomposeNormalPdf(context,plan.pages) as? NormalPdfRecompositionResult.Ready
                        ?: error("Unable to render packet")
                    temporary = pdf.file
                    PreparedPacket(pdf.file,guards,"Document packet-" + UUID.randomUUID().toString().take(8) + ".pdf")
                }
            }
        } catch (failure: Throwable) {
            temporary?.let(::deleteNormalPdfRecomposition)
            throw failure
        }
    }

    suspend fun save(packet: PreparedPacket, uri: Uri, allowed: () -> Boolean) = withContext(Dispatchers.IO) {
        val job = coroutineContext
        fun checkCurrent() { job.ensureActive(); if (!allowed()) throw CancellationException("Packet closed") }
        checkCurrent()
        val resolver = context.contentResolver
        if (uri.scheme != "content" || uri.authority == context.packageName + ".fileprovider") throw PacketDestinationUnavailable()
        val expected = workflowDigest(packet.file.inputStream(),packet.file.length(),::checkCurrent)
        // Some providers implement writable opens differently. Refuse populated files before asking for write access.
        resolver.openFileDescriptor(uri,"r")?.use { existing ->
            if (existing.statSize != 0L) throw PacketDestinationUnavailable()
        } ?: throw PacketDestinationUnavailable()
        val descriptor = resolver.openFileDescriptor(uri,"rw") ?: throw PacketDestinationUnavailable()
        descriptor.use { fd ->
            if (fd.statSize != 0L || packet.guards.chunked(40).any { !workflowDifferentSources(context,fd,uri,it) })
                throw PacketDestinationUnavailable()
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(ParcelFileDescriptor.dup(fd.fileDescriptor)).use { output ->
                    packet.file.inputStream().use { input ->
                        val buffer = ByteArray(65536)
                        while (true) {
                            checkCurrent()
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer,0,n)
                        }
                        output.flush()
                    }
                }
                val actual = resolver.openInputStream(uri)?.let { workflowDigest(it,packet.file.length(),::checkCurrent) }
                checkCurrent()
                check(actual == expected)
            } catch (failure: Throwable) {
                // The opened file was empty. Roll back only this descriptor, never delete a provider URI.
                runCatching { Os.ftruncate(fd.fileDescriptor,0) }
                throw failure
            }
        }
    }
}
