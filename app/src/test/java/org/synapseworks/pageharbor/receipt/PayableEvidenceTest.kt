package org.synapseworks.pageharbor.receipt

import org.junit.Assert.*
import org.junit.Test
import org.synapseworks.pageharbor.ocr.*

class PayableEvidenceTest {
    private fun total(text: String, layout: OcrPageLayout? = null): String? {
        val result = checkNotNull(ReceiptParser.parse(text, layout))
        assertEquals(text, result.source)
        assertEquals(result.fields, ReceiptParser.reparse(result, ReceiptRules()).fields)
        return result.draft().normalized(ReceiptRules())!![ReceiptField.TOTAL]
    }

    @Test fun independentRetailAndInvoiceLayouts() {
        val examples = listOf(
            "QUAY FOODS\nSUBTOTAL 11.88\nCoupons 1.00\nT O T A L .... €10.88\nCASH 20.00\nCHANGE 9.12" to "10.88",
            "Market\nTVA 9% 1,20\nT O T A L DE PLATĂ 14, 53 LEI\nREST 0,47" to "14.53",
            "DINER\nTotal VAT 2.71\nT0TAL EUR 33.25\nVisa 33.25" to "33.25",
            "Farmacie\nTOTAL FĂRĂ TVA 35,10\nT0TAL TVA 3,16\nDE PLATĂ 38,26 RON" to "38.26",
            "Fuel\nTax 23% 10.00\nGRAND TOTAL 1,230. 00 EUR" to "1230.00",
            "Bon fiscal\nREDUCERE -2,10\nT0TAL: RON 1.200,50" to "1200.50",
            "INVOICE\nPrevious balance 9.10\nBALANCE DUE €17.20" to "17.20",
            "FACTURA\nT O T A L DE PLATA: 1.229, 91 LEI" to "1229.91",
            "TOTAL TTC 12,30" to "12.30", "GESAMT 1.234,88 EUR" to "1234.88", "TOTALE € 7,99" to "7.99",
        )
        examples.forEachIndexed { id, (source, expected) -> assertEquals("case $id", expected, total(source)) }
    }

    @Test fun partialWordSegmentationDoesNotLoseTotalsOrTaxPrecedence() {
        for (alias in listOf("TOTAL", "T0TAL")) for (mask in 0..15) {
            val label = buildString {
                alias.forEachIndexed { index, c ->
                    append(c)
                    if ((mask and (1 shl index)) != 0) append(' ')
                }
            }
            assertEquals("6.15", total("SUB $label 5.00\n$label VAT 1.15\n$label 6.15"))
            assertNull(total("$label 6.15\nTOTAL 6.16"))
        }
        assertNull(total("T O TAL6.15"))
        assertNull(total("T O TAL 6.1S"))
        assertNull(total("T O TAK 6.15"))
    }

    @Test fun alternateLabelsCannotBypassConflicts() {
        for (alias in listOf("T0TAL", "T O T A L", "BALANCE DUE", "GESAMT", "TOTALE", "TOTAL TTC")) {
            assertNull(total("TOTAL 9.90\n$alias 8.00"))
            assertNull(total("$alias 8.00\nAMOUNT DUE 9.90"))
            assertEquals("9.90", total("TOTAL 9.90\n$alias 9,90"))
        }
    }

    @Test fun neverGuessFinancialEvidence() {
        val labels = listOf("SUB T O T A L", "T0TAL VAT", "TOTAL TVA", "TOTAL EXCL VAT", "Cash tendered",
            "Card payment", "CHANGE", "TOTAL DISCOUNT", "REFUND", "PREVIOUS BALANCE DUE",
            "LOYALTY SAVINGS", "TOTAL SAVINGS", "TOTALE IVA", "GESAMT NETTO", "T0TAL ITEMS")
        for (label in labels) assertNull(total("$label 9.50"))
        for (tail in listOf("1,2O", "1O.20", "12,3", "12, 3", "1.200,EUR20", "1, 200.00",
                "4 8.30", "9.50 8.00", "12.30 23%", "12.30%", "8.00\nTOTAL 9.00", "\n9.00",
                "EUR 12.30 USD", "12.30 EUR 1.20", "9,99 discount", "2, 0 1")) {
            assertNull(total("T0TAL $tail"))
        }
    }

    @Test fun positionedLabelRequiresAlignedEvidence() {
        fun read(y: Float, extra: Boolean): String? {
            val lines = mutableListOf(OcrTextLine("T O T A L", OcrTextBounds(5f,100f,175f,140f)),
                OcrTextLine("23,91", OcrTextBounds(500f,y,650f,y+40)))
            if (extra) lines += OcrTextLine("11,90", OcrTextBounds(300f,y,410f,y+40))
            return total(lines.joinToString("\n") { it.text }, OcrPageLayout(700,300,lines=lines))
        }
        assertEquals("23.91", read(110f,false))
        assertNull(read(110f,true))
        assertNull(read(145f,false))
    }

    @Test fun fusedPayableRequiresAnExactDecimalWithinASupportedPaymentSummary() {
        assertEquals("18.37", total("Grocer\nVAT 3.19\nTOTAL18.37\nCash 20.00"))
        assertEquals("18.37", total("Grocer\n\nVAT 3.19\n\nTOTAL18.37\n \nCash 20.00"))
        assertNull(total("VAT 3.19\nOther item\nTOTAL18.37\nCash 20.00"))
        assertNull(total("VAT 3.19\nTOTAL18.37\nRefund 4.00\nCash 20.00"))
        assertNull(total("VAT 3.19\nTOTAL18.37\nCash 20.00\nTOTAL19.37"))
        assertEquals("94.20", total("Farmacie\nTVA 7,77\nTotal94,20\nNumerar 100,00"))
        assertEquals("3.55", total("TAX 0.55\nTOTAL3.55\nCard 3.55"))
        assertNull(total("TOTAL18.37"))
        assertEquals("-18.37", total("TOTAL-18.37"))
        assertNull(total("VAT 3.19\nTOTAL18.37"))
        assertNull(total("Refund\nTOTAL18.37\nCash 20.00"))
        assertNull(total("VAT 3.19\nTOTAL18.37\nCash 10.00"))
        assertNull(total("VAT 3.19\nTOTAL18.37\nCard 20.00"))
        assertNull(total("VAT 3.19 EUR\nTOTAL18.37\nCash 20.00 USD"))
        assertNull(total("VAT 3.19\nTOTAL18.37\nCash 20.00\nAMOUNT DUE 15.18"))
        assertNull(total("TOTAL 22.00\nVAT 3.19\nTOTAL18.37\nCash 20.00"))
        assertNull(total("VAT 3.19\nTOTAL18.37\nCash 20.00\nChange 2.00"))
        for (row in listOf("TOTALVAT3.19", "TOTALTVA3.19", "SUBTOTAL18.37", "TOTAL EX VAT18.37",
                "TOTAL excl. tax18.37", "TOTAL18.37 cleaner", "ITEM TOTAL18.37", "TOTAL18.37 12.22",
                "TOTAL18.3", "TOTAL18.3T", "TOTAL18, 37", "TOTAL18.377", "TOTAL018.37", "TOTAL18",
                "TOTAL--18.37", "TOTAL 18.37 EUR USD", "PREVIOUS TOTAL18.37", "DISCOUNT TOTAL18.37")) {
            assertNull(row, total("VAT 3.19\n$row\nCash 20.00"))
        }
    }

    @Test fun fusedRowsWithCurrencyOrBrokenLabelsStillFlagConflictingTotals() {
        val variants = listOf(
            "TOTAL14.90 EUR", "T0TAL14.90", "T O T A L14.90", "TOTAL14,90€",
            "TOTALEUR14.90", "TOTALRON14,90", "TOTAL14.90 EUR.", "TOTAL14, 90",
            "TOTAL14.90\u00a0EUR", "TOTAL1,234.50", "TOTAL14.90€",
        )
        for (alternate in variants) {
            assertNull(alternate, total("VAT 1.15\nTOTAL6.15\nCash 20.00\n$alternate"))
            assertNull(alternate, total("GROCER\nAMOUNT DUE 12.30\n$alternate"))
            assertNull(alternate, total("$alternate\nTOTAL 12.30"))
            assertNull(alternate, total("VAT 1.15\n$alternate\nCash 20.00"))
        }
    }

    @Test fun matchingFusedRowsAndUnrelatedDescriptionsPreserveAnExplicitTotal() {
        assertEquals("12.30", total("TOTAL 12.30\nTOTAL12,30 EUR"))
        assertEquals("12.30", total("SUBTOTAL14.90\nTotal 12.30"))
        assertEquals("12.30", total("TOTAL VAT 2.60\nTotal 12.30"))
        assertEquals("12.30", total("TOTAL14 cleanser\nTotal 12.30"))
    }
}
