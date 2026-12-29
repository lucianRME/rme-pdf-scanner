package org.synapseworks.pageharbor.receipt

import org.junit.Assert.*
import org.junit.Test
import org.synapseworks.pageharbor.ocr.*

class ReceiptRegionalTest {
    private val expected = mapOf(
        ReceiptField.MERCHANT to "TEST MARKET", ReceiptField.DATE to "2026-12-24",
        ReceiptField.CURRENCY to "RON", ReceiptField.SUBTOTAL to "20.00",
        ReceiptField.TAX to "3.80", ReceiptField.TOTAL to "21.80",
        ReceiptField.TENDER to "25.00", ReceiptField.CHANGE to "3.20",
        ReceiptField.DISCOUNT to "-2.00", ReceiptField.REFUND to "-1.00",
    )

    @Test fun romanianFiscalReceipt() {
        val text = "TEST MARKET\nBON FISCAL\nDATA: 24.12.2026 ORA 13:15\nSUBTOTAL 20,00\n" +
            "REDUCERE -2,00\nTOTAL TVA 3,80\nTOTAL DE PLATĂ 21,80 LEI\nNUMERAR 25,00\nREST 3,20\nRETUR -1,00"
        assertEquals(expected, ReceiptParser.parse(text)!!.draft().normalized(ReceiptRules()))
    }

    @Test fun irishReceiptWithTimeRateAndDottedLeaders() {
        val text = "TEST MARKET\n24-12-2026 13:15:21\nSub Total €20.00\nDiscount -2.00\n" +
            "VAT @ 23 % €3.80\nTOTAL EUR ...... 21.80\nCash tendered 25.00\nChange due 3.20\nRefund -1.00"
        assertEquals(expected + (ReceiptField.CURRENCY to "EUR"),
            ReceiptParser.parse(text)!!.draft().normalized(ReceiptRules()))
    }

    @Test fun oneMissingBoxDoesNotBreakOtherRows() {
        val lines = listOf(OcrTextLine("BON FISCAL"),
            OcrTextLine("13,90", OcrTextBounds(680f,200f,850f,238f)),
            OcrTextLine("TOTAL", OcrTextBounds(20f,198f,220f,239f)),
            OcrTextLine("TVA", OcrTextBounds(20f,290f,200f,330f)),
            OcrTextLine("1,99", OcrTextBounds(680f,350f,840f,390f)))
        val r = ReceiptParser.parse(lines.joinToString("\n") { it.text }, OcrPageLayout(900,600,lines=lines))!!
        assertEquals(mapOf(ReceiptField.TOTAL to "13.90"), r.draft().normalized(ReceiptRules()))
        assertEquals(listOf(2,1), r.fields.getValue(ReceiptField.TOTAL).candidates.single().rows.single().indices)
    }

    @Test fun ambiguousAndUnsafeEvidenceNeverBecomesVerifiedMoney() {
        for (text in listOf("TOTAL TVA 2,00 4,00", "TVA 19%", "TVA 19 %", "TOTAL DE PLATA 2O,00",
            "TOTAL 1,00\nTOTAL DE PLATA 2,00", "REST 12.30 1.20", "CARD **** 1234", "TOTAL ITEMS 4", "TOTAL 1 20",
            "Data expirării 24.12.2026", "Data 02.03.2026", "VALID UNTIL 20-10-2027", "BON FISCAL")) {
            assertTrue(text, ReceiptParser.parse(text)!!.draft().values.isEmpty())
        }
        assertNull(ReceiptParser.parse("TOTAL 1€20")!!.draft().values[ReceiptField.TOTAL])
        assertNull(ReceiptValues.date("24.12/2026"))
        assertEquals("2026-03-02", ReceiptValues.date("02.03.2026",ReceiptDateOrder.DMY))
    }
}
