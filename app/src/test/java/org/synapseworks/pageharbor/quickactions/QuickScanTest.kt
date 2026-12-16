package org.synapseworks.pageharbor.quickactions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickScanTest {
    private val app = "org.synapseworks.pageharbor.phase2test"

    @Test fun stableActionsRoundTripInTheirOwnPackageOnly() {
        assertEquals(listOf("scan_document", "scan_receipt", "scan_id_card"), QuickScan.entries.map { it.id })
        QuickScan.entries.forEach {
            assertEquals(it, QuickScan.parse(app, it.action(app)))
            assertNull(QuickScan.parse("org.synapseworks.pageharbor", it.action(app)))
        }
    }

    @Test fun noImplicitFallbackToTheCamera() {
        listOf(null, "", "android.intent.action.MAIN", "scan_document", "$app.quick.scan_document ",
            "$app.quick.SCAN_RECEIPT", "$app.quick.scan", "$app.quick.scan_id_card?output=1"
        ).forEach { assertNull(QuickScan.parse(app, it)) }
    }
}
