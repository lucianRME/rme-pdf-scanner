package org.synapseworks.pageharbor.library.paperwork

internal data class PaperworkPage(
    val documentId: String, val title: String, val pageId: String, val position: Int, val text: String,
)

internal data class PurchaseReference(val kind: String, val value: String, val line: String)

internal data class PaperworkSuggestion(
    val documentId: String, val pageId: String, val position: Int, val line: String,
    val otherId: String, val otherTitle: String, val otherPageId: String, val otherPosition: Int,
    val otherLine: String, val kind: String,
    val sellerLine: String?, val otherSellerLine: String?,
)

internal object PaperworkMatch {
    private val reference = Regex(
        """^\s*(serial(?:\s+(?:number|no\.?))?|s/n|order(?:\s+(?:number|no\.?|id))?|invoice(?:\s+(?:number|no\.?|id))?)(?:\s*[:#-]\s*|\s+)([a-z0-9]+(?:[-/][a-z0-9]+)*)\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val eligible = Regex("""^\s*(?:(?:product|limited|manufacturer|sales|tax|commercial)\s+)?(?:warranty|guarantee|invoice)(?:\s+(?:certificate|statement|terms))?\s*$""", RegexOption.IGNORE_CASE)

    private val seller = Regex("""^\s*(?:merchant|seller|retailer)\s*:\s*(.{2,80})\s*$""", RegexOption.IGNORE_CASE)
    private val spacing = Regex("""\s+""")

    private fun sellerLine(text: String): Pair<String, String>? {
        val sellers = text.lineSequence().mapNotNull { line ->
            seller.matchEntire(line)?.let {
                it.groupValues[1].trim().replace(spacing, " ").lowercase(java.util.Locale.ROOT) to line.trim()
            }
        }.distinctBy { it.first }.take(2).toList()
        return sellers.singleOrNull()
    }

    fun references(text: String): List<PurchaseReference> = text.lineSequence().mapNotNull { line ->
        if (line.length > 180) return@mapNotNull null
        val match = reference.matchEntire(line) ?: return@mapNotNull null
        val value = match.groupValues[2].uppercase(java.util.Locale.ROOT)
        if (value.length !in 5..48 || value.none(Char::isDigit) || value.toSet().size < 3) return@mapNotNull null
        val label = match.groupValues[1]
        val kind = when {
            label.startsWith("order", true) -> "Order"
            label.startsWith("invoice", true) -> "Invoice"
            else -> "Serial"
        }
        PurchaseReference(kind, value, line.trim())
    }.distinctBy { it.kind to it.value }.take(17).toList().let { if (it.size > 16) emptyList() else it }

    fun compare(source: PaperworkPage, other: PaperworkPage): PaperworkSuggestion? {
        if (source.documentId == other.documentId || other.text.lineSequence().none { eligible.matches(it) }) return null
        val sourceRefs = references(source.text)
        val otherRefs = references(other.text)
        val pairs = sourceRefs.flatMap { a -> otherRefs.filter { it.kind == a.kind }.map { a to it } }
        // An order number can cover multiple items. Conflicting serials disqualify that match.
        if (pairs.any { (a,b) -> a.value != b.value }) return null
        val (a,b) = pairs.firstOrNull { it.first.kind == "Serial" } ?: pairs.firstOrNull() ?: return null
        val sourceSeller = sellerLine(source.text)
        val otherSeller = sellerLine(other.text)
        // Order and invoice numbers are scoped to a seller. Require that independent evidence.
        if (a.kind != "Serial" && (sourceSeller == null || sourceSeller.first != otherSeller?.first)) return null
        return PaperworkSuggestion(source.documentId, source.pageId, source.position, a.line,
            other.documentId, other.title, other.pageId, other.position, b.line, a.kind,
            sourceSeller?.second.takeIf { a.kind != "Serial" }, otherSeller?.second.takeIf { a.kind != "Serial" })
    }
}
