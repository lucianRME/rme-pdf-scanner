package org.synapseworks.pageharbor.receipt

import org.synapseworks.pageharbor.ocr.*
import java.text.Normalizer
import kotlin.math.abs

// Preserve the established workbook evidence labels independently of the display locale.
internal enum class ReceiptHint(val workbookLabel: String) {
    OVERFLOW("Too many candidates — review source"),
    ABSENT("Missing — enter if known"),
    CONFLICT("Uncertain or conflicting — review source"),
    HEADER("Header suggestion — verify merchant"),
    SUGGESTION("Label/format suggestion — verify")
}

internal data class ReceiptRow(val indices: List<Int>, val text: String, val bounds: OcrTextBounds? = null) {
    override fun toString() = "ReceiptRow(<redacted>)"
}
internal data class ReceiptCandidate(val raw: String, val normalized: String?, val rows: List<ReceiptRow>) {
    override fun toString() = "ReceiptCandidate(<redacted>)"
}
internal data class ReceiptSuggestion(val value: String?, val candidates: List<ReceiptCandidate>, val hint: ReceiptHint) {
    val status get() = hint.workbookLabel
    override fun toString() = "ReceiptSuggestion(<redacted>)"
}
internal data class ReceiptExtraction(val source: String, val rows: List<ReceiptRow>, val fields: Map<ReceiptField, ReceiptSuggestion>) {
    fun draft() = ReceiptDraft(fields.mapNotNull { (f,s) -> s.value?.let { f to it } }.toMap())
    override fun toString() = "ReceiptExtraction(<redacted>)"
}

internal object ReceiptParser {
    // Only the whole label token may contain an OCR zero or spaced capitals.
    // Reuse it in tax and net labels so they keep precedence over payable totals.
    private const val TOTAL_TOKEN = """t[ \t]*[o0][ \t]*t[ \t]*a[ \t]*l"""
    // Match compound labels before TOTAL. A tax summary is not the amount paid.
    private val moneyLabels = listOf(
        ReceiptField.SUBTOTAL to """sub[\s-]*$TOTAL_TOKEN|$TOTAL_TOKEN\s+(?:f[aă]r[aă]\s+tva|excl\.?\s+vat)""",
        ReceiptField.TAX to """(?:$TOTAL_TOKEN\s+)?(?:tax|vat|tva)(?:\s+$TOTAL_TOKEN)?""",
        ReceiptField.CHANGE to """change(?:\s+due)?|rest(?:\s+de\s+dat)?""",
        ReceiptField.DISCOUNT to "discount|reducere|reduceri",
        ReceiptField.REFUND to "refund|retur|rambursare",
        ReceiptField.TENDER to """cash(?:\s+tendered)?|tender(?:ed)?|paid|numerar|plat[ăa]\s+card""",
        ReceiptField.TENDER to """card(?:\s+bancar)?|(?:credit|debit)\s+card|visa\s+debit|contactless""",
        ReceiptField.TOTAL to """grand\s+$TOTAL_TOKEN|balance\s+due|gesamt|totale|$TOTAL_TOKEN(?:\s+(?:due|ttc|inc\.?\s+vat|cu\s+tva|de\s+plat[ăa]))?|amount\s+(?:due|payable)|(?:sum[ăa]\s+)?de\s+plat[ăa]""",
    ).map { (field, label) -> field to Regex("^(?:$label)\\b\\s*:?\\s*", RegexOption.IGNORE_CASE) }
    private val cashLabel = Regex("""^(?:cash|numerar)\b""", RegexOption.IGNORE_CASE)
    private val merchantLabel = Regex("^(merchant|store|comerciant|magazin)\\s*:\\s*(.+)$", RegexOption.IGNORE_CASE)
    // Fold accents on known label tokens only. Never transliterate the evidence or monetary digits.
    private val labelWord = Regex("""[\p{L}\p{M}]+""")
    private val marks = Regex("""\p{M}+""")
    private val taxWords = setOf("VAT", "TVA", "FARA")
    private fun taxLabels(line: String) = labelWord.replace(line) { token ->
        val folded = marks.replace(Normalizer.normalize(token.value, Normalizer.Form.NFD), "")
        if (folded.uppercase() in taxWords) folded else token.value
    }
    private val datePattern = Regex("""(?<![0-9])(?:[0-9]{4} *- *[0-9]{2} *- *[0-9]{2}|[0-9]{1,2} *([./-]) *[0-9]{1,2} *\1 *[0-9]{4})(?![0-9])""")
    private val dateLabel = Regex("""^(?:(?:transaction\s+)?date|data(?:\s+tranzac[tț]iei)?)\b\s*:?\s*(?=[0-9])""", RegexOption.IGNORE_CASE)
    private val timeSuffix = Regex("""(?:ora\s*:?\s*)?[0-9]{1,2} *: *[0-9]{2}(?: *: *[0-9]{2})?""", RegexOption.IGNORE_CASE)
    private val spacedDecimal = Regex("""[+-]?(?:[0-9]+ *[.,]|[0-9]{1,3}(?:,[0-9]{3})+ *\.|[0-9]{1,3}(?:\.[0-9]{3})+ *,) *[0-9]{2}""")
    private fun suggestion(field: ReceiptField, raw: String): String = when {
        field == ReceiptField.DATE -> raw.replace(" ", "")
        field.monetary && spacedDecimal.matches(raw) -> raw.replace(" ", "")
        else -> raw
    }
    private val currencyPattern = Regex("(?<![\\p{L}])(?:EUR|USD|GBP|CAD|AUD|RON|LEI|CHF|US\\$|CA\\$|AU\\$)(?![\\p{L}])|[€£$]", RegexOption.IGNORE_CASE)
    // Only the strict form can supply a suggestion, subject to surrounding payment evidence.
    private val fusedTotal = Regex("""TOTAL(?:0|[1-9][0-9]{0,8})[.,][0-9]{2}""", RegexOption.IGNORE_CASE)
    // OCR may attach a currency or split a label. Use such rows only to detect conflicts.
    // Parse the tail separately so a currency code directly after TOTAL retains its left boundary.
    private val fusedTotalEvidence = Regex("""$TOTAL_TOKEN(?=[A-Z0-9])(.+)""", RegexOption.IGNORE_CASE)
    private val fusedMoney = Regex(
        """(?:(?:${currencyPattern.pattern})[\s\p{Zs}]*)?([0-9][0-9.,]*[.,][\s\p{Zs}]*[0-9]{2})(?:[\s\p{Zs}]*(?:${currencyPattern.pattern}))?[.,:;!*]?""",
        RegexOption.IGNORE_CASE,
    )
    private val leader = Regex("^\\.{2,}\\s*")
    private val taxRate = Regex("^@?\\s*[0-9]{1,2}(?:[.,][0-9]{1,2})?\\s*%\\s*:?\\s*")
    private val cardLabel = Regex("card|visa|contactless", RegexOption.IGNORE_CASE)
    private val cardSuffix = Regex("""[0-9]{4}""")
    private val amountPattern = Regex("(?<![A-Za-z0-9.,])(?:\\([0-9][0-9.,]*\\)|[+-]?[0-9][0-9.,]*)(?![A-Za-z0-9.,%])")
    fun parse(text: String, layout: OcrPageLayout? = null, rules: ReceiptRules = ReceiptRules(), check: () -> Unit = {}): ReceiptExtraction? {
        if(text.length > 32768 || text.lineSequence().count() > 256) return null
        val lines = layout?.lines?.takeIf { it.isNotEmpty() } ?: text.lines().map(::OcrTextLine)
        if(lines.size > 256 || lines.sumOf { it.text.length } > 32768 || lines.any { it.text.length > 1024 }) return null
        return extract(text, rows(lines, check), rules, check)
    }
    /** Re-evaluate explicit formats without retaining the full OCR element graph. */
    fun reparse(source: ReceiptExtraction, rules: ReceiptRules) = extract(source.source, source.rows, rules) {}
    private fun rows(lines: List<OcrTextLine>, check: () -> Unit): List<ReceiptRow> {
        val result = mutableListOf<ReceiptRow>()
        val indexed = lines.mapIndexed { i,l -> ReceiptRow(listOf(i), l.text, l.bounds) }
        if (indexed.none { it.bounds != null }) return indexed
        for(row in indexed.filter { it.bounds != null }.sortedWith(compareBy<ReceiptRow> { it.bounds!!.top }.thenBy { it.bounds!!.left })) {
            check(); val b = row.bounds!!
            val index = result.indexOfLast { r -> val a = r.bounds!!
                (a.right <= b.left || b.right <= a.left) && abs((a.top+a.bottom-b.top-b.bottom)/2) <= minOf(a.bottom-a.top,b.bottom-b.top)*0.45f }
            if(index < 0) result += row else {
                val old = result[index]; val a = old.bounds!!
                val parts=if(a.left <= b.left) listOf(old,row) else listOf(row,old)
                result[index] = ReceiptRow(parts.flatMap { it.indices }, parts.joinToString(" ") { it.text }, OcrTextBounds(minOf(a.left,b.left),minOf(a.top,b.top),maxOf(a.right,b.right),maxOf(a.bottom,b.bottom)))
            }
        }
        // Preserve unplaced lines as separate evidence. Never pair them by proximity in the text.
        if (indexed.any { it.bounds == null }) {
            result += indexed.filter { it.bounds == null }
            result.sortBy { it.indices.minOrNull() }
        }
        return result
    }
    private fun extract(text: String, rows: List<ReceiptRow>, rules: ReceiptRules, check: () -> Unit): ReceiptExtraction {
        val candidates = ReceiptField.entries.associateWith { mutableListOf<ReceiptCandidate>() }
        val overflow = mutableSetOf<ReceiptField>()
        fun add(f: ReceiptField, raw: String, row: ReceiptRow) {
            val list = candidates.getValue(f)
            if(list.size >= 16) { overflow += f; return }
            list += ReceiptCandidate(raw, ReceiptValues.normalize(f,suggestion(f, raw),rules), listOf(row))
        }
        var labelledMerchant = false
        for(row in rows) {
            check(); val s = row.text.trim()
            merchantLabel.matchEntire(s)?.let { labelledMerchant = true; add(ReceiptField.MERCHANT,it.groupValues[2],row) }
            // Transaction-labelled or standalone dates only; avoid expiry/order-number guesses.
            val date = datePattern.find(s)
            if (date != null && (dateLabel.containsMatchIn(s) || (date.range.first == 0 &&
                    s.substring(date.range.last + 1).trim().let { it.isEmpty() || timeSuffix.matches(it) }))) {
                for (m in datePattern.findAll(s)) add(ReceiptField.DATE, m.value, row)
            }
            for(m in currencyPattern.findAll(s)) add(ReceiptField.CURRENCY,m.value,row)
            val labelled = taxLabels(s)
            val (f, label) = moneyLabels.firstNotNullOfOrNull { (field, pattern) ->
                pattern.find(labelled)?.let { field to it }
            } ?: continue
            val tail = labelled.substring(label.range.last + 1)
            // A payable must be one monetary expression. Neither a tax percentage
            // nor competing currencies identify which amount the customer owes.
            if (f == ReceiptField.TOTAL && ('%' in tail || currencyPattern.findAll(tail).drop(1).any())) {
                add(f, tail, row)
                continue
            }
            val printed = currencyPattern.replace(tail, " ").trim()
            val amount = leader.replaceFirst(printed, "")
            val rest = if (f == ReceiptField.TAX) taxRate.replaceFirst(amount, "") else amount
            // Check the final decimal after removing leaders and tax rates. Removing
            // currency must never turn e.g. "... 48,EUR40" into "48, 40".
            if (' ' in rest && spacedDecimal.matches(rest) && !tail.contains(rest)) {
                add(f, tail, row)
                continue
            }
            if (rest.isEmpty() && f == ReceiptField.TAX && taxRate.matches(amount)) continue
            // A bare four-digit card reference may be the end of the account number.
            if (f == ReceiptField.TENDER && cardSuffix.matches(rest) &&
                cardLabel.containsMatchIn(label.value)) continue
            val matches = amountPattern.findAll(rest).toList()
            // A row containing competing amounts or an OCR-corrupted suffix stays uncertain.
            if(matches.size == 1) {
                val m = matches.single(); val remainder = rest.removeRange(m.range).trim()
                if(remainder.isEmpty() || remainder.matches(Regex("[0-9]+(?:[.,][0-9]+)?%"))) add(f,m.value,row)
                else add(f,rest,row)
            } else add(f,rest,row)
        }
        if(!labelledMerchant) {
            val first = rows.firstOrNull { it.text.isNotBlank() }
            first?.text?.trim()?.takeIf { s -> s.any(Char::isLetter) && s.none(Char::isDigit) &&
                !s.matches(Regex("(?i)receipt|invoice|thank you|tax receipt|bon fiscal|factură|factura")) && currencyPattern.find(s)==null && moneyLabels.none { it.second.containsMatchIn(s) } && !s.contains(':')
            }?.let { add(ReceiptField.MERCHANT,it,first) }
        }
        val currencyCandidates=candidates.getValue(ReceiptField.CURRENCY)
        val definite=currencyCandidates.mapNotNull { it.normalized }.distinct()
        if(definite.size==1 && definite.single() in setOf("USD","CAD","AUD")) {
            for(i in currencyCandidates.indices) if(currencyCandidates[i].raw=="$") currencyCandidates[i]=currencyCandidates[i].copy(normalized=definite.single())
        }
        val fused = rows.mapIndexedNotNull { index, row ->
            val tail = fusedTotalEvidence.matchEntire(row.text.trim())?.groupValues?.get(1) ?: return@mapIndexedNotNull null
            fusedMoney.matchEntire(tail)?.let { index to it.groupValues[1] }
        }
        // Never let an earlier or later fused row hide a conflicting payable.
        val explicit = candidates.getValue(ReceiptField.TOTAL).isNotEmpty()
        for ((index, value) in fused) {
            if (explicit || (fused.size == 1 && overflow.isEmpty() &&
                    fusedTotal.matches(rows[index].text.trim()) &&
                    supportsFusedTotal(rows, index, value, candidates, rules))) {
                add(ReceiptField.TOTAL, value, rows[index])
            }
        }
        val fields = candidates.mapValues { (f,list) ->
            val normalized = list.map { it.normalized }.distinct()
            val good = f !in overflow && normalized.size == 1 && normalized[0] != null
            ReceiptSuggestion(if(good) { if(f==ReceiptField.CURRENCY) normalized[0] else suggestion(f, list.first().raw) } else null, list,
                when { f in overflow -> ReceiptHint.OVERFLOW; list.isEmpty() -> ReceiptHint.ABSENT
                    !good -> ReceiptHint.CONFLICT
                    f==ReceiptField.MERCHANT && !labelledMerchant -> ReceiptHint.HEADER
                    else -> ReceiptHint.SUGGESTION })
        }
        return ReceiptExtraction(text,rows,fields)
    }

    private fun supportsFusedTotal(
        rows: List<ReceiptRow>, index: Int, raw: String,
        candidates: Map<ReceiptField, List<ReceiptCandidate>>, rules: ReceiptRules,
    ): Boolean {
        val tax = candidates.getValue(ReceiptField.TAX).singleOrNull() ?: return false
        val tender = candidates.getValue(ReceiptField.TENDER).singleOrNull() ?: return false
        // The text recognizer inserts empty lines between blocks. Skip only
        // those separators, without joining any label to a different amount row.
        val before = rows.subList(0, index).lastOrNull { it.text.isNotBlank() }
        val after = rows.subList(index + 1, rows.size).firstOrNull { it.text.isNotBlank() } ?: return false
        if (tax.rows.single() != before || tender.rows.single() != after) return false
        val currencies = candidates.getValue(ReceiptField.CURRENCY).map { it.normalized }.distinct()
        if (null in currencies || currencies.size > 1) return false
        if (candidates.getValue(ReceiptField.REFUND).isNotEmpty() ||
            candidates.getValue(ReceiptField.DISCOUNT).isNotEmpty()) return false
        val amount = ReceiptValues.amount(raw, rules.decimals) ?: return false
        val total = amount.toBigDecimal()
        val vat = tax.normalized?.toBigDecimal() ?: return false
        val paid = tender.normalized?.toBigDecimal() ?: return false
        if (vat.signum() <= 0 || vat >= total || paid < total) return false
        if (paid > total && !cashLabel.containsMatchIn(after.text.trim())) return false
        val summary = mutableMapOf(ReceiptField.TOTAL to amount)
        for (field in listOf(ReceiptField.TAX, ReceiptField.SUBTOTAL, ReceiptField.CHANGE, ReceiptField.TENDER)) {
            val values = candidates.getValue(field)
            if (values.isNotEmpty()) summary[field] = values.singleOrNull()?.normalized ?: return false
        }
        return ReceiptValues.warnings(summary).isEmpty()
    }
}
