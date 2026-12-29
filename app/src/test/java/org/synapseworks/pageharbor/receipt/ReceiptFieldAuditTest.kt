package org.synapseworks.pageharbor.receipt

import org.junit.Assert.assertEquals
import org.junit.Test

/** Separate parser truth from camera OCR. A dash means leave this field empty. */
class ReceiptFieldAuditTest {
    private val cases = listOf(
        "QUAY CAFE|19/02/2026 12:14|Sub-total €10.00|VAT 23% 2.30|Grand total €12.30|Visa debit 12.30" to
            "QUAY CAFE|2026-02-19|EUR|10.00|2.30|12.30|12.30|-|-|-",
        "Store: WEST SHOP|Date: 25-03-2026|Subtotal EUR 12.30|Discount (1.00)|Total 11.30|Cash 20.00|Change 8.70" to
            "WEST SHOP|2026-03-25|EUR|12.30|-|11.30|20.00|8.70|-1.00|-",
        "NORTH PAPER|2026-01-21|Total inc VAT €1,024.65|Debit card 1,024.65" to
            "NORTH PAPER|2026-01-21|EUR|-|-|1024.65|1024.65|-|-|-",
        "GLASS KITCHEN|Date 03/04/2026|Total VAT EUR 1.24|Amount due 10.44|Card 10.44" to
            "GLASS KITCHEN|-|EUR|-|1.24|10.44|10.44|-|-|-",
        "KITE STORE|VAT @ 13.5% 1.35|VAT @ 23% 2.30|TOTAL €23.65|Contactless 23.65" to
            "KITE STORE|-|EUR|-|-|23.65|23.65|-|-|-",
        "PARK MARKET|DATE 31/01/2026|Total 5.00|Total due EUR 6.00" to
            "PARK MARKET|2026-01-31|EUR|-|-|-|-|-|-|-",
        "ROSE BOOKS|€|Refund -3.50|TOTAL -3.50|Transaction date 2026-05-20" to
            "ROSE BOOKS|2026-05-20|EUR|-|-|-3.50|-|-|-|-3.50",
        "CLIFF SHOP|Total 9.40 EUR|AMOUNT PAYABLE 10.45" to
            "CLIFF SHOP|-|EUR|-|-|-|-|-|-|-",
        "FIELD MART|Total: 7.99|TOTAL 7.99|CARD **** 1040|EUR" to
            "FIELD MART|-|EUR|-|-|7.99|-|-|-|-",
        "EAST FRUIT|SUBTOTAL 11.00|DISCOUNT -1.50|TOTAL EUR 9.50|CARD 4.00|Cash 5.50" to
            "EAST FRUIT|-|EUR|11.00|-|9.50|-|-|-1.50|-",
        "BAKERY|21.11.2026|TOTAL 12.45%|VAT 23%|CARD ENDING 0552" to
            "BAKERY|2026-11-21|-|-|-|-|-|-|-|-",
        "CITY TRAM|DATE 2026-03-30|TOTAL 5.40|TOTAL PAID EUR 6.90" to
            "CITY TRAM|2026-03-30|EUR|-|-|-|-|-|-|-",
        "PIAȚA VERDE|BON FISCAL|DATA 23.05.2026 ORA 16:43|SUBTOTAL 10,00|TVA 19% 1,90|TOTAL LEI 11,90|NUMERAR 20,00|REST 8,10" to
            "PIAȚA VERDE|2026-05-23|RON|10.00|1.90|11.90|20.00|8.10|-|-",
        "Magazin: FLOARE|24/06/2026|TOTAL FĂRĂ TVA 100,00|TOTAL TVA 19,00|TOTAL CU TVA 119,00 RON|PLATĂ CARD 119,00" to
            "FLOARE|2026-06-24|RON|100.00|19.00|119.00|119.00|-|-|-",
        "MOARA|21-03-2026|TOTAL DE PLATĂ 2.045,90 LEI|CARD BANCAR 2.045,90" to
            "MOARA|2026-03-21|RON|-|-|2045.90|2045.90|-|-|-",
        "LUMINA|DATA TRANZACȚIEI: 17.12.2026|TOTAL TVA 4,25|DE PLATA 27,00 RON|CARD 27,00" to
            "LUMINA|2026-12-17|RON|-|4.25|27.00|27.00|-|-|-",
        "CARTE|DATA 02.03.2026|TOTAL 15,10|TOTAL DE PLATA 12,20 LEI|REDUCERE -2,90" to
            "CARTE|-|RON|-|-|-|-|-|-2.90|-",
        "SAT|SUMĂ DE PLATĂ LEI 40,00|NUMERAR 50,00|REST DE DAT 10,00" to
            "SAT|-|RON|-|-|40.00|50.00|10.00|-|-",
        "PORT|TOTAL LEI 12,00|SUMA DE PLATA 18,00" to
            "PORT|-|RON|-|-|-|-|-|-|-",
        "TEI|DATA 2026-07-26|TOTAL LEI -8,45|RETUR -8,45" to
            "TEI|2026-07-26|RON|-|-|-8.45|-|-|-|-8.45",
        "LIVADA|TVA 9%|TOTAL DE PLATA 1O,50 LEI|CARD **** 2222" to
            "LIVADA|-|RON|-|-|-|-|-|-|-",
        "RÂU|TOTAL 24,50 RON|TOTAL TVA 3,60|CASH 30,00|REST 5,50" to
            "RÂU|-|RON|-|3.60|24.50|30.00|5.50|-|-",
        "STEJAR|30.02.2026|SUBTOTAL 54,50|REDUCERI -4,50|TOTAL LEI 50,00|PLATA CARD 50,00" to
            "STEJAR|-|RON|54.50|-|50.00|50.00|-|-4.50|-",
        "GARA|Data 31.12.2026|TOTAL RON 9,00 10,00|CARD 10,00|TVA 19 % 1,60" to
            "GARA|2026-12-31|RON|-|1.60|-|10.00|-|-|-",
    )

    @Test fun cardReferencesAreNotPayments() {
        for (label in listOf("CARD", "DEBIT CARD", "VISA DEBIT", "CONTACTLESS", "CARD BANCAR")) {
            for (reference in listOf("1234", "**** 1234")) {
                val receipt = requireNotNull(ReceiptParser.parse("STORE\nTOTAL 5.00\n$label $reference"))
                assertEquals(null, receipt.fields.getValue(ReceiptField.TENDER).value)
                assertEquals("5.00", receipt.fields.getValue(ReceiptField.TOTAL).value)
            }
        }
    }

    @Test fun labeledValuesAndConflicts() {
        var mistakes = 0
        for ((i, fixture) in cases.withIndex()) {
            val parsed = requireNotNull(ReceiptParser.parse(fixture.first.replace('|', '\n')))
            val values = requireNotNull(parsed.draft().normalized(ReceiptRules()))
            val expected = fixture.second.split('|')
            assertEquals(ReceiptField.entries.size, expected.size)
            for (field in ReceiptField.entries) {
                val truth = expected[field.ordinal].takeUnless { it == "-" }
                val status = when {
                    truth == null && values[field] == null -> "absent"
                    values[field] == truth -> "correct"
                    values[field] == null -> "missing"
                    else -> "incorrect"
                }
                println("receipt-score $i $field $status")
                if (status == "missing" || status == "incorrect") mistakes++
            }
        }
        assertEquals(0, mistakes)
    }
}
