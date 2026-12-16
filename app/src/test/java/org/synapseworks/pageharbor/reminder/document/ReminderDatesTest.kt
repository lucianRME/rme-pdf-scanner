package org.synapseworks.pageharbor.reminder.document

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class ReminderDatesTest {
    @Test fun preservesExactLineAndRejectsPurchaseAndIncidentalDates() {
        val line = "  Warranty expires on: 23 March 2030  "
        val found = ReminderDates.evidence("p",2,"Purchased: 2029-03-23\n" + line + "\nPlease call in 2030\nRenewal fee: 199.00\nRenewal term: 12 months\nRenewal date: 12/31/2031")
        assertEquals(listOf(ReminderKind.WARRANTY,ReminderKind.RENEWAL),found.map { it.kind })
        assertEquals(line,found.first().line)
        assertEquals(2,found.first().position)
        assertEquals(listOf("2030-03-23","2031-12-31"),found.map { it.suggested.toString() })
    }

    @Test fun ambiguousInvalidAndMultipleDatesRequireUserInput() {
        val lines = listOf("Renew by: 03/04/2031","Warranty ends: 2030-02-30","Renewal: 2030-03-04 or 2030-03-05")
        assertEquals(lines,ReminderDates.evidence("p",0,lines.joinToString("\n")).map { assertNull(it.suggested); it.line })
        assertNull(ReminderDates.entered("03/04/2031"))
        assertNull(ReminderDates.entered("2031-02-29"))
        assertEquals(LocalDate.of(2032,2,29),ReminderDates.entered("2032-02-29"))
    }

    @Test fun localNineFollowsTimeZoneAndDaylightSaving() {
        val dublin = ZoneId.of("Europe/Dublin")
        fun utc(d: String, zone: ZoneId) = Instant.ofEpochMilli(ReminderDates.alertAt(LocalDate.parse(d).toEpochDay(),zone)).toString()
        assertEquals("2027-03-27T09:00:00Z",utc("2027-03-27",dublin))
        assertEquals("2027-03-28T08:00:00Z",utc("2027-03-28",dublin))
        assertEquals("2027-03-28T13:00:00Z",utc("2027-03-28",ZoneId.of("America/New_York")))
    }
}
