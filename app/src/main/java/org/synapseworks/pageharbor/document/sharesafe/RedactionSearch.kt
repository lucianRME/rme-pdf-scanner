package org.synapseworks.pageharbor.document.sharesafe

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.synapseworks.pageharbor.document.redaction.RedactionBounds
import org.synapseworks.pageharbor.document.redaction.RedactionCoordinateSpace
import org.synapseworks.pageharbor.document.redaction.RedactionRegion
import org.synapseworks.pageharbor.document.redaction.RedactionRegionId
import org.synapseworks.pageharbor.document.redaction.RedactionTarget
import org.synapseworks.pageharbor.document.redaction.RedactionTargetKind
import org.synapseworks.pageharbor.ocr.MlKitOcrEngine

/** One ephemeral editor, owned and invalidated by ShareSafeCopyWorkflowViewModel. */
internal class RedactionSearch(
    private val input: ShareSafeDocumentInput,
    private val scope: CoroutineScope,
    private val changed: () -> Unit,
) {
    val pages = input.pages.map { SearchPage(it.source) }
    private var recognition: Job? = null
    private var matching: Job? = null
    private var index = emptyList<RedactionIndex>()
    private var serial = 0
    private class Mask(val region: RedactionRegion, val match: Occurrence?, val minimum: RedactionBounds?)
    private var masks by mutableStateOf(input.pages.map { page -> page.redactions.map { Mask(it, null, null) } })

    var query by mutableStateOf("")
        private set
    var terms by mutableStateOf(emptyList<String>())
        private set
    var progress by mutableStateOf<Int?>(null)
        private set
    var refreshed by mutableStateOf(false)
        private set
    var searching by mutableStateOf(false)
        private set
    var results by mutableStateOf(RedactionMatches())
        private set
    var incomplete by mutableStateOf(emptyList<Int>())
        private set
    var page by mutableIntStateOf(0)
        private set
    var position by mutableIntStateOf(0)
        private set
    var active by mutableStateOf<RedactionRegionId?>(null)
        private set
    var reviewing by mutableStateOf(false)
        private set

    val current get() = results.hits.getOrNull(position)?.takeIf { it.occurrence.page == page }
    val regions get() = masks[page].map { it.region }
    val selected get() = masks.flatten().mapNotNull { it.match }.toSet()
    val activeIsAutomatic get() = masks[page].any { it.region.id == active && it.match != null }
    val affected get() = masks.count { it.isNotEmpty() }
    val manual get() = masks.sumOf { list -> list.count { it.match == null } }
    val refreshing get() = index.isNotEmpty() && progress != null
    val busy get() = searching || progress != null
    val canPreview get() = !busy && affected > 0 && !results.truncated
    val canRefresh get() = !busy && selected.isEmpty() && input.pages.any { !it.corrected }

    fun start(initial: String) {
        query = initial
        load(refresh = false)
    }

    fun load(refresh: Boolean) {
        if (busy || (refresh && !canRefresh)) return
        progress = 0
        recognition = scope.launch {
            try {
                val engine = MlKitOcrEngine(recoverTableCells = false)
                val updated = pages.mapIndexed { i, page ->
                    ensureActive()
                    val value = withContext(Dispatchers.Default) {
                        val original = page.source.effectiveOcr?.text.orEmpty()
                        if (!refresh || input.pages[i].corrected) RedactionIndex.manual(original)
                        else try {
                            page.recognize(engine) { !isActive }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            RedactionIndex.manual(original)
                        }
                    }
                    progress = i + 1
                    value
                }
                index = updated
                incomplete = index.indices.filter { index[it].incomplete }
                refreshed = refresh
                progress = null
                find()
            } finally {
                progress = null
            }
        }
    }

    fun cancelRecognition() {
        if (index.isNotEmpty()) recognition?.cancel()
    }

    fun edit(value: String) {
        if (progress != null || reviewing || value == query) return
        query = value
        find()
    }

    fun addTerm() {
        if (query.isBlank() || busy) return
        terms = (terms + query).distinct()
        query = ""
        find()
    }

    fun removeTerm(value: String) {
        if (busy || reviewing) return
        terms = terms - value
        find()
    }

    private fun find() {
        matching?.cancel()
        searching = true
        results = RedactionMatches()
        val queries = terms + query
        matching = scope.launch {
            delay(100)
            val found = withContext(Dispatchers.Default) {
                RedactionIndex.search(index, queries) { ensureActive() }
            }
            results = found
            val retained = found.hits.map { it.occurrence }.toSet()
            if (!found.truncated && selected.any { it !in retained }) {
                masks = masks.map { list -> list.filter { it.match == null || it.match in retained } }
                changed()
            }
            searching = false
            goToMatch(0)
        }
    }

    fun goToPage(index: Int) {
        page = index.coerceIn(pages.indices)
        if (current == null) {
            position = results.hits.indexOfFirst { it.occurrence.page == page }
        }
        active = if (reviewing) null else current?.let { hit ->
            masks[page].firstOrNull { it.match == hit.occurrence }?.region?.id
        }
    }

    fun goToMatch(delta: Int) {
        val hits = results.hits
        if (hits.isEmpty()) return
        position = when {
            delta == 0 -> 0
            current != null -> Math.floorMod(position + delta, hits.size)
            delta > 0 -> hits.indexOfFirst { it.occurrence.page > page }.takeIf { it >= 0 } ?: 0
            else -> hits.indexOfLast { it.occurrence.page < page }.takeIf { it >= 0 } ?: hits.lastIndex
        }
        goToPage(hits[position].occurrence.page)
    }

    private fun mask(p: Int, bounds: RedactionBounds, occurrence: Occurrence?): Mask {
        val id = ++serial
        val region = RedactionRegion(
            RedactionRegionId("match-$id"), RedactionCoordinateSpace.SOURCE_NORMALIZED, bounds,
            RedactionTarget(RedactionTargetKind.DOCUMENT_PAGE, pages[p].source.pageId), true, id,
        )
        return Mask(region, occurrence, bounds.takeIf { occurrence != null })
    }

    fun select(all: Boolean) {
        if (reviewing || busy || results.truncated) return
        val chosen = selected
        val hits = if (all) results.hits else listOfNotNull(current)
        val byPage = hits.filter { it.boxes.isNotEmpty() && it.occurrence !in chosen }
            .groupBy { it.occurrence.page }
        if (byPage.isEmpty()) return
        // Keep selected terms searchable when the user types a second query.
        if (query.isNotBlank()) terms = (terms + query).distinct()
        masks = masks.mapIndexed { i, list ->
            list + byPage[i].orEmpty().flatMap { hit -> hit.boxes.map { mask(i, it, hit.occurrence) } }
        }
        active = masks[page].firstOrNull { it.match == current?.occurrence }?.region?.id
        changed()
    }

    fun clear() {
        if (reviewing) return
        masks = masks.map { list -> list.filter { it.match == null } }
        active = null
        changed()
    }

    fun addManual() {
        if (reviewing) return
        val added = mask(page, RedactionBounds(0.25f, 0.4f, 0.75f, 0.55f), null)
        replace(masks[page] + added)
        active = added.region.id
    }

    fun focus(id: RedactionRegionId) {
        if (!reviewing) active = id
    }

    fun adjust(bounds: RedactionBounds) {
        if (reviewing || active == null) return
        replace(masks[page].map {
            if (it.region.id != active) return@map it
            val minimum = it.minimum
            val safe = if (minimum == null) bounds else RedactionBounds(
                minOf(minimum.left, bounds.left), minOf(minimum.top, bounds.top),
                maxOf(minimum.right, bounds.right), maxOf(minimum.bottom, bounds.bottom),
            )
            Mask(it.region.copy(bounds = safe), it.match, minimum)
        })
    }

    fun remove(id: RedactionRegionId? = active, match: Occurrence? = null) {
        if (reviewing) return
        val occurrence = match ?: masks[page].firstOrNull { it.region.id == id }?.match
        replace(masks[page].filterNot { if (occurrence == null) it.region.id == id else it.match == occurrence })
        active = null
    }

    private fun replace(list: List<Mask>) {
        masks = masks.toMutableList().apply { set(page, list) }
        changed()
    }

    fun review(enabled: Boolean) {
        if (enabled && !canPreview) return
        reviewing = enabled
        goToPage(if (enabled && masks[page].isEmpty()) masks.indexOfFirst { it.isNotEmpty() } else page)
    }

    fun confirmedInput(snapshot: ShareSafeDocumentInput): ShareSafeDocumentInput? {
        if (!reviewing || !canPreview || snapshot.pages.size != pages.size ||
            pages.indices.any { pages[it].source !== snapshot.pages[it].source } ||
            pages.map { it.source.pageId }.distinct().size != pages.size
        ) return null
        return snapshot.copy(pages = snapshot.pages.mapIndexed { i, page ->
            // No OCR layer, including unpositioned, corrected and duplicate hidden text.
            page.copy(
                source = page.source.copy(effectiveOcr = null, ocrProvenance = null),
                redactions = masks[i].mapIndexed { order, mask -> mask.region.copy(order = order) },
            )
        })
    }

    fun close() {
        matching?.cancel()
        recognition?.cancel()
        query = ""
        terms = emptyList()
        results = RedactionMatches()
        index = emptyList()
    }
}
