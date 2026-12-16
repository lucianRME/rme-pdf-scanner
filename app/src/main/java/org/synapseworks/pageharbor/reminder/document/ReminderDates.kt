package org.synapseworks.pageharbor.reminder.document

import org.synapseworks.pageharbor.receipt.ReceiptValues
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatterBuilder
import java.time.format.ResolverStyle
import java.util.Locale

internal enum class ReminderKind(val label: String) { RENEWAL("Renewal"), WARRANTY("Warranty") }

internal data class ReminderEvidence(
    val pageId: String, val position: Int, val kind: ReminderKind, val line: String, val suggested: LocalDate?,
)

internal object ReminderDates {
    private val label = Regex(
        """^\s*(?:[-•]\s*)?(renewal(?:\s+(?:date|due))?|renews(?:\s+on)?|renew\s+by|warranty\s+(?:ends?|expires?|expiry|expiration|valid\s+until)(?:\s+(?:date|on))?)\s*(?::\s*|\s+)(.+?)\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val dateLike = Regex(
        """\b(?:\d{1,4}[-/.]\d{1,2}[-/.]\d{1,4}|\d{1,2}\s+\p{L}{3,12}\s+\d{4}|\p{L}{3,12}\s+\d{1,2},?\s+\d{4})\b"""
    )
    private val namedDates = listOf("d MMM uuuu","d MMMM uuuu","MMM d, uuuu","MMMM d, uuuu").map {
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(it).toFormatter(Locale.ENGLISH)
            .withResolverStyle(ResolverStyle.STRICT)
    }

    fun evidence(pageId: String, position: Int, text: String): List<ReminderEvidence> =
        text.lineSequence().filter { it.length <= 240 }.mapNotNull { line ->
            val match = label.matchEntire(line) ?: return@mapNotNull null
            val value = match.groupValues[2].trim()
            if (!dateLike.containsMatchIn(value)) return@mapNotNull null
            val kind = if (match.groupValues[1].startsWith("warranty", true)) ReminderKind.WARRANTY else ReminderKind.RENEWAL
            val date = ReceiptValues.date(value)?.let(LocalDate::parse) ?: namedDates.firstNotNullOfOrNull {
                try { LocalDate.parse(value, it) } catch (_: java.time.DateTimeException) { null }
            }
            ReminderEvidence(pageId,position,kind,line,date)
        }.distinctBy { it.line }.take(16).toList()

    fun entered(value: String): LocalDate? = if (Regex("""[0-9]{4}-[0-9]{2}-[0-9]{2}""").matches(value))
        ReceiptValues.date(value)?.let(LocalDate::parse) else null

    fun alertAt(day: Long, zone: ZoneId): Long =
        LocalDate.ofEpochDay(day).atTime(9,0).atZone(zone).toInstant().toEpochMilli()
}
