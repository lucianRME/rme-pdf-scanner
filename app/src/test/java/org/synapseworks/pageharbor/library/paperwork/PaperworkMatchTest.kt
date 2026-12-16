package org.synapseworks.pageharbor.library.paperwork

import org.junit.Assert.*
import org.junit.Test

class PaperworkMatchTest {
    private val receipt = PaperworkPage("a","Receipt","a1",0,"Seller: Camera Store\nReceipt\nOrder: UK-44712\nSerial: AX-12345")
    private fun other(text: String) = PaperworkPage("b","Scan","b2",1,text)

    @Test fun exactLabelledReferenceKeepsOriginalLinesAndPages() {
        val hit = requireNotNull(PaperworkMatch.compare(receipt,other("Warranty certificate\nS/N:ax-12345")))
        assertEquals("Serial: AX-12345",hit.line)
        assertEquals("S/N:ax-12345",hit.otherLine)
        assertEquals(1,hit.otherPosition)
        assertEquals("Order",PaperworkMatch.compare(receipt,other("Invoice\nRetailer: CAMERA Store\nOrder #UK-44712"))?.kind)
    }

    @Test fun sharedMerchantModelOrderOrPartialSerialCannotOverrideAConflict() {
        for (content in listOf("Warranty\nRetailer", "Warranty\nModel: AX-12345", "Invoice\nOrder: UK-44712",
            "Invoice\nMerchant: Different Store\nOrder: UK-44712",
            "Warranty\nSerial: AX-123456","Warranty\nSerial: AX-1234S",
            "Warranty\nOrder: UK-44712\nSerial: AX-99999", "Receipt\nInvoice number: UK-44712",
            "Invoice\nSerial: UK-44712", "Warranty\nTotal: 12345")) {
            assertNull(PaperworkMatch.compare(receipt,other(commonMerchant(content))))
        }
        assertNull(PaperworkMatch.compare(receipt,receipt.copy(text="Warranty\nSerial: AX-12345")))
    }

    private fun commonMerchant(content: String) = "Retailer\n" + content

    @Test fun excessiveOrAmbiguousReferencesAreNotSilentlyTruncatedToAMatch() {
        val many = (1..20).joinToString("\n") { "Serial: OTHER-1234$it" }
        assertNull(PaperworkMatch.compare(receipt,other("Warranty\nSerial: AX-12345\n$many")))
        assertNull(PaperworkMatch.compare(receipt,other("Warranty\nSerial: AX-12345 and AX-12346")))
    }
}
