package org.synapseworks.pageharbor

import org.junit.Assert.*
import org.junit.Test
import org.synapseworks.pageharbor.document.session.*

class ScanSyncEligibilityTest {
    @Test fun onlyEntirelyNewCameraScansQualifyForAutomaticCopies() {
        val page = DocumentPage(DocumentPageId(1), DocumentResource("source", DocumentResourceOwnership.USER_OR_EXTERNAL), DocumentSourceCategory.SCAN)
        val scan = DocumentSession(listOf(page))
        assertTrue(ScanSyncCopies.eligible(scan))
        assertFalse(ScanSyncCopies.eligible(DocumentSession()))
        assertFalse(ScanSyncCopies.eligible(scan.copy(libraryDocument = LibraryDocumentReference("id","title",null))))
        for (category in DocumentSourceCategory.entries.filter { it != DocumentSourceCategory.SCAN }) {
            val imported = page.copy(id=DocumentPageId(2),sourceCategory=category)
            assertFalse(ScanSyncCopies.eligible(DocumentSession(listOf(imported))))
            assertFalse(ScanSyncCopies.eligible(DocumentSession(listOf(page,imported))))
        }
    }
}
