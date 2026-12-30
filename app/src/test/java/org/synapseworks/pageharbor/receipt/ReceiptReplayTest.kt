package org.synapseworks.pageharbor.receipt

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ReceiptReplayTest {
    private fun total(text: String) = ReceiptParser.parse(text)!!.draft().normalized(ReceiptRules())!![ReceiptField.TOTAL]

    @Test fun accentedTax() = assertEquals("23.65", total("Total VÀT 3.65\nTOTAL EUR 23.65"))
    @Test fun accentedNet() = assertEquals("48.40", total("TOTAL FẮRĂ TVA 40,00\nTOTAL DE PLATA RON 48,40"))
    @Test fun spacedMoney() = assertEquals("48.40", total("TOTAL DE PLATA RON 48, 40"))
    @Test fun spacedDate() = assertEquals("2026-11-23",
        ReceiptParser.parse("DATA 23. 11.2026 ORA 14: 36")!!.draft().normalized(ReceiptRules())!![ReceiptField.DATE])

    @Test fun spacingNeverRepairsAmbiguousAmounts() {
        for (row in listOf("48, 4", "48, 4O", "48,EUR40", "... 48,EUR40", "... 48 , EUR 40", "48 , EUR 40", "4 8,40", "48, 40 56", "48, 40\nTOTAL 48,41")) {
            assertNull(total("TOTAL $row"))
        }
        assertEquals("48.40", total("TOTAL ... RON 48, 40"))
        val text = "TOTAL FẰRĂ TVA 40,00\nTOTAL 48, 40 RON"
        val extraction = ReceiptParser.parse(text)!!
        assertEquals("48, 40", extraction.fields.getValue(ReceiptField.TOTAL).candidates.single().raw)
        assertEquals("48.40", total(text))
        assertEquals(text, extraction.source)
    }

    @Test fun archivedSyntheticSheets() {
        val root = System.getenv("RME_REPLAY") ?: return
        val rows = mutableListOf<String>()
        var correct = 0
        for (i in listOf("02", "03", "12", "13")) for (kind in listOf("clean", "plain", "live")) {
            val mode = if (kind == "live") "live" else "digital"
            val text = File(root, "$mode/$i-110/$kind.txt").readText()
            val result = ReceiptParser.parse(text)!!
            assertEquals(text, result.source)
            val actual = result.draft().normalized(ReceiptRules())!!
            if (actual[ReceiptField.TOTAL] == if (i.endsWith("2")) "23.65" else "48.40") correct++
            rows += "$i-$kind\t" + result.fields.entries.joinToString("\t") { (k,v) ->
                "$k=" + (actual[k] ?: if (v.candidates.isEmpty()) "missing" else "review")
            }
        }
        File(System.getenv("RME_AUDIT"), "replay.tsv").writeText(rows.joinToString("\n"))
        assertEquals(12, correct)
    }
}
