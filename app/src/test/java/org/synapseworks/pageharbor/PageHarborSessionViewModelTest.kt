package org.synapseworks.pageharbor

import org.synapseworks.pageharbor.document.session.DocumentAcquisitionMode
import androidx.lifecycle.ViewModelStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.synapseworks.pageharbor.document.searchablepdf.SearchablePdfSaveState
import org.synapseworks.pageharbor.document.importing.DocumentImportError
import org.synapseworks.pageharbor.document.importing.DocumentImportOrigin
import org.synapseworks.pageharbor.document.importing.DocumentImportPreparationResult
import org.synapseworks.pageharbor.document.importing.DocumentImportUiState
import org.synapseworks.pageharbor.document.session.AcquiredDocumentPage
import org.synapseworks.pageharbor.document.session.AcquiredResource
import org.synapseworks.pageharbor.document.session.DocumentAcquisitionCoordinator
import org.synapseworks.pageharbor.document.session.DocumentInputLimits
import org.synapseworks.pageharbor.document.session.DocumentAcquisitionError
import org.synapseworks.pageharbor.document.session.DocumentImageMetadata
import org.synapseworks.pageharbor.document.session.DocumentPage
import org.synapseworks.pageharbor.document.session.DocumentPageId
import org.synapseworks.pageharbor.document.session.DocumentPageRotation
import org.synapseworks.pageharbor.document.session.DocumentResource
import org.synapseworks.pageharbor.document.session.DocumentResourceCleaner
import org.synapseworks.pageharbor.document.session.DocumentResourceOwnership
import org.synapseworks.pageharbor.document.session.DocumentSourceCategory
import org.synapseworks.pageharbor.document.session.DocumentSession
import org.synapseworks.pageharbor.document.session.LibraryDocumentReference
import org.synapseworks.pageharbor.document.session.OwnedTemporaryFile
import org.synapseworks.pageharbor.document.session.PendingResourceRegistrationResult
import org.synapseworks.pageharbor.image.DocumentFilter
import org.synapseworks.pageharbor.ocr.OcrPageResult
import org.synapseworks.pageharbor.ocr.OcrResult
import org.synapseworks.pageharbor.ocr.OcrUiState
import org.synapseworks.pageharbor.scanner.ScannerSpikeState
import org.synapseworks.pageharbor.ui.PageHarborScreen

private const val LEGACY_TEST_PAGE_COUNT = 20

class PageHarborSessionViewModelTest {
    @Test
    fun explicitAppendPreservesUnsavedOcrOnTheOriginalPage() {
        val session = completedSession("A")
        val recognized = OcrUiState.Success(OcrResult(listOf(OcrPageResult(0, "Alpha"))))
        session.ocrUiState = recognized
        assertEquals(ScannerRequestMode.ADD_PAGES, session.beginScannerRequest(ScannerRequestMode.ADD_PAGES))
        session.completeScannerReferencesForTest(scanSummary(1), scannedPageReferences = listOf("B"))
        assertEquals(listOf("A", "B"), session.pageReferences())
        assertEquals(recognized, session.ocrUiState)
    }

    @Test
    fun lateOcrDuringNewCapturePreservesSavedDocumentAndUnsavedRecognition() {
        val session = PageHarborSessionViewModel()
        session.openLibraryDocument(librarySession("A"))
        val before = session.documentSession
        assertEquals(ScannerRequestMode.INITIAL_SCAN, session.beginScannerRequest())
        val recognized = OcrUiState.Success(OcrResult(listOf(OcrPageResult(0, "Alpha"))))
        session.ocrUiState = recognized
        session.completeScannerReferencesForTest(scanSummary(1), scannedPageReferences = listOf("B"))
        assertEquals(before, session.documentSession)
        assertEquals(recognized, session.ocrUiState)
    }

    @Test
    fun recoveredLibraryDraftCannotBeReplacedByANewCapture() {
        val session = PageHarborSessionViewModel()
        val draft = org.synapseworks.pageharbor.document.recovery.EditorDraft(librarySession("A"), null, null)
        assertEquals(true, session.installRecoveredDraft(draft))
        session.resetTransientStateForRecreation()
        assertEquals(null, session.beginScannerRequest())
        assertEquals(null, session.beginContinuousRequest())
        assertEquals(false, session.beginImportRequest(DocumentImportOrigin.PICKER))
        assertEquals(draft.session, session.documentSession)
        assertEquals(ScannerRequestMode.ADD_PAGES, session.beginScannerRequest(ScannerRequestMode.ADD_PAGES))
        session.cancelScannerRequest()
        assertEquals(draft.session, session.documentSession)
    }

    @Test
    fun librarySearchOpenResolvesStablePageIdAgainstCurrentOrder() {
        val viewModel = PageHarborSessionViewModel()
        val reordered = librarySession("page-three", "page-one", "page-two")

        assertEquals(true, viewModel.openLibraryDocument(reordered, "page-two"))

        assertEquals("page-two", viewModel.openedPagePersistentId)
        assertEquals(2, viewModel.ocrSelectedPageIndex)
        assertEquals(1L, viewModel.openedPageRequestId)
    }

    @Test
    fun librarySearchOpenFallsBackSafelyWhenMatchedPageWasDeleted() {
        val viewModel = PageHarborSessionViewModel()

        assertEquals(true, viewModel.openLibraryDocument(librarySession("page-one"), "deleted"))

        assertEquals(null, viewModel.openedPagePersistentId)
        assertEquals(0, viewModel.ocrSelectedPageIndex)
        assertEquals(PageHarborScreen.ScanResult, viewModel.screen)
    }

    @Test
    fun librarySearchOpenHandlesFirstAndLastStablePagesAcrossRequests() {
        val viewModel = PageHarborSessionViewModel()

        assertEquals(
            true,
            viewModel.openLibraryDocument(
                librarySession("page-one", "page-two", "page-three"),
                "page-one",
            ),
        )
        assertEquals("page-one", viewModel.openedPagePersistentId)
        assertEquals(0, viewModel.ocrSelectedPageIndex)
        val firstRequestId = viewModel.openedPageRequestId

        assertEquals(
            true,
            viewModel.openLibraryDocument(
                librarySession("page-three", "page-two", "page-one"),
                "page-one",
            ),
        )
        assertEquals("page-one", viewModel.openedPagePersistentId)
        assertEquals(2, viewModel.ocrSelectedPageIndex)
        assertEquals(firstRequestId + 1L, viewModel.openedPageRequestId)
    }

    @Test
    fun imageImportCreatesTheSameSharedSessionUsedByScannerPages() {
        val session = PageHarborSessionViewModel()

        assertEquals(true, session.beginImportRequest(DocumentImportOrigin.PICKER))
        session.completeImportRequest(importSuccess("selected-1", "selected-2"))

        assertEquals(listOf("selected-1", "selected-2"), session.pageReferences())
        assertEquals(
            listOf(DocumentSourceCategory.SELECTED_IMAGE, DocumentSourceCategory.SELECTED_IMAGE),
            session.documentPages.map(DocumentPage::sourceCategory),
        )
        assertEquals(PageHarborScreen.ScanResult, session.screen)
        assertEquals(
            DocumentImportUiState.Completed(2, skippedItems = 0, appended = false),
            session.importUiState,
        )
    }

    @Test
    fun newCaptureProtectsUnsavedEditsAcrossProviders() {
        val session = completedSession("scan-A")
        val original = session.documentSession
        assertEquals(false, session.beginImportRequest(DocumentImportOrigin.INBOUND_SHARE))
        assertEquals(null, session.beginScannerRequest())
        assertEquals(null, session.beginContinuousRequest())
        assertEquals(original, session.documentSession)
    }

    @Test
    fun newGoogleScanFromSavedDocumentRetainsOriginalOnCancellationAndDetachesOnSuccess() {
        val session = PageHarborSessionViewModel()
        for (screen in listOf(PageHarborScreen.Home, PageHarborScreen.ScanResult)) {
            session.openLibraryDocument(librarySession("A"))
            val original = session.documentSession
            session.screen = screen
            assertEquals(ScannerRequestMode.INITIAL_SCAN, session.beginScannerRequest())
            session.cancelScannerRequest()
            assertEquals(original, session.documentSession)
            assertEquals(ScannerRequestMode.INITIAL_SCAN, session.beginScannerRequest())
            session.completeScannerReferencesForTest(scanSummary(1), scannedPageReferences = listOf("B"))
            assertEquals(listOf("B"), session.pageReferences())
            assertEquals(null, session.documentSession.libraryDocument)
        }
    }

    @Test
    fun changedSavedDocumentRequiresSaveAndExplicitAddKeepsItsTarget() {
        val session = PageHarborSessionViewModel()
        session.openLibraryDocument(librarySession("A"))
        session.setPageFilter(session.documentPages.single().id.value, DocumentFilter.GRAYSCALE)
        val edited = session.documentSession
        assertEquals(null, session.beginScannerRequest())
        assertEquals(false, session.beginImportRequest(DocumentImportOrigin.PICKER))
        assertEquals(ScannerRequestMode.ADD_PAGES, session.beginScannerRequest(ScannerRequestMode.ADD_PAGES))
        session.completeScannerReferencesForTest(scanSummary(1), scannedPageReferences = listOf("B"))
        assertEquals(edited.libraryDocument, session.documentSession.libraryDocument)
        assertEquals(edited.pages.single(), session.documentPages.first())
        assertEquals(2, session.documentPages.size)
    }

    @Test
    fun renderedPdfPagesUseTheSharedPageModel() {
        val session = PageHarborSessionViewModel()

        session.beginImportRequest(DocumentImportOrigin.PICKER)
        session.completeImportRequest(
            importSuccess("pdf-page-1", sourceCategory = DocumentSourceCategory.RENDERED_PDF_PAGE),
        )

        assertEquals(DocumentSourceCategory.RENDERED_PDF_PAGE, session.documentPages.single().sourceCategory)
        assertEquals("image/jpeg", session.documentPages.single().contentType)
    }

    @Test
    fun fileImportMayExceedTheScannerTwentyPageLimitWithoutTruncation() {
        val session = PageHarborSessionViewModel()
        val references = pageTokens(LEGACY_TEST_PAGE_COUNT + 5)

        assertEquals(true, session.beginImportRequest(DocumentImportOrigin.PICKER))
        session.completeImportRequest(importSuccess(*references.toTypedArray()))

        assertEquals(references, session.pageReferences())
        assertEquals(LEGACY_TEST_PAGE_COUNT + 5, session.documentPages.size)
        assertEquals(
            DocumentImportUiState.Completed(
                importedPages = LEGACY_TEST_PAGE_COUNT + 5,
                skippedItems = 0,
                appended = false,
            ),
            session.importUiState,
        )
    }

    @Test
    fun cancelledImportKeepsAnActiveDocumentUnchanged() {
        val session = completedSession("scan-1", "scan-2")

        session.beginImportRequest(DocumentImportOrigin.PICKER, DocumentAcquisitionMode.APPEND)
        session.cancelImportRequest()

        assertEquals(listOf("scan-1", "scan-2"), session.pageReferences())
        assertEquals(DocumentImportUiState.Cancelled, session.importUiState)
        assertEquals(PageHarborScreen.ScanResult, session.screen)
    }

    @Test
    fun partialImportReportsSkippedItemsAndPreservesDeterministicOrder() {
        val session = PageHarborSessionViewModel()

        session.beginImportRequest(DocumentImportOrigin.PICKER)
        session.completeImportRequest(importSuccess("first", "third", skippedItems = 1))

        assertEquals(listOf("first", "third"), session.pageReferences())
        assertEquals(
            DocumentImportUiState.Completed(2, skippedItems = 1, appended = false),
            session.importUiState,
        )
    }

    @Test
    fun staleImportCompletionIsRejectedAfterCancellation() {
        val session = completedSession("existing")

        session.beginImportRequest(DocumentImportOrigin.PICKER, DocumentAcquisitionMode.APPEND)
        session.cancelImportRequest()
        session.completeImportRequest(importSuccess("stale"))

        assertEquals(listOf("existing"), session.pageReferences())
        assertEquals(
            DocumentImportUiState.Error(DocumentImportError.INTERRUPTED),
            session.importUiState,
        )
    }

    @Test
    fun activeImportBlocksOtherAcquisitionUntilItEnds() {
        val session = PageHarborSessionViewModel()

        assertEquals(true, session.beginImportRequest(DocumentImportOrigin.PICKER))
        assertEquals(false, session.beginImportRequest(DocumentImportOrigin.INBOUND_SHARE))
        assertEquals(null, session.beginScannerRequest())
        session.cancelImportRequest()
        assertEquals(ScannerRequestMode.INITIAL_SCAN, session.beginScannerRequest())
    }

    @Test
    fun recreationInterruptsImportAndCleansRegisteredOwnedResources() {
        val cleaner = RecordingCleaner()
        val session = PageHarborSessionViewModel(
            DocumentAcquisitionCoordinator(resourceCleaner = cleaner),
        )
        session.beginImportRequest(DocumentImportOrigin.PICKER)
        session.registerPendingAcquisitionResources(listOf(ownedAcquiredResource("pending-import")))

        session.resetTransientStateForRecreation()

        assertEquals(listOf("pending-import"), cleaner.deletedReferences)
        assertEquals(DocumentImportUiState.Idle, session.importUiState)
        assertEquals(PageHarborScreen.Home, session.screen)
    }

    @Test
    fun removingOwnedPageCleansOnlyTheDetachedResource() {
        val cleaner = RecordingCleaner()
        val session = PageHarborSessionViewModel(
            DocumentAcquisitionCoordinator(resourceCleaner = cleaner),
        )
        session.installDocumentSessionForTest(
            DocumentSession(
                pages = listOf(
                    ownedPage(1L, "remove-me"),
                    ownedPage(2L, "keep-me"),
                ),
            ),
        )

        assertEquals(true, session.removePage(1L))

        assertEquals(listOf("keep-me"), session.pageReferences())
        assertEquals(listOf("remove-me"), cleaner.deletedReferences)
    }

    @Test
    fun movingPagesKeepsStableIdentityAndInvalidatesDerivedState() {
        val session = completedSession("first", "second", "third")
        session.ocrUiState = OcrUiState.Success(
            OcrResult(listOf(OcrPageResult(pageIndex = 0, text = "old order"))),
        )
        val secondId = session.documentPages[1].id.value

        assertEquals(true, session.movePage(secondId, -1))

        assertEquals(listOf("second", "first", "third"), session.pageReferences())
        assertEquals(secondId, session.documentPages.first().id.value)
        assertEquals(OcrUiState.Idle, session.ocrUiState)
        assertEquals(false, session.movePage(secondId, -1))
    }

    @Test
    fun effectiveDocumentMutationsAdvanceRevisionAndNoOpsDoNot() {
        val session = completedSession("first", "second")
        val initialRevision = session.documentRevision
        val first = session.documentPages.first()
        val originalOrder = session.documentPages.map { it.id.value }

        assertEquals(false, session.setPageFilter(first.id.value, DocumentFilter.ORIGINAL))
        assertEquals(false, session.setPageFilter(Long.MAX_VALUE, DocumentFilter.GRAYSCALE))
        assertEquals(false, session.rotatePageClockwise(Long.MAX_VALUE))
        assertEquals(false, session.reorderPages(originalOrder))
        assertEquals(false, session.reorderPages(emptyList()))
        assertEquals(initialRevision, session.documentRevision)

        assertEquals(true, session.setPageFilter(first.id.value, DocumentFilter.GRAYSCALE))
        assertEquals(initialRevision + 1L, session.documentRevision)
        assertEquals(true, session.rotatePageClockwise(first.id.value))
        assertEquals(initialRevision + 2L, session.documentRevision)
        assertEquals(true, session.reorderPages(originalOrder.reversed()))
        assertEquals(initialRevision + 3L, session.documentRevision)
    }

    @Test
    fun successfulAcquisitionAndClearAdvanceDocumentRevision() {
        val session = completedSession("first")
        val initialRevision = session.documentRevision

        assertEquals(ScannerRequestMode.ADD_PAGES, session.beginScannerRequest(ScannerRequestMode.ADD_PAGES))
        session.completeScannerReferencesForTest(
            scanSummary(pageCount = 1),
            scannedPageReferences = listOf("second"),
        )
        assertEquals(initialRevision + 1L, session.documentRevision)

        session.clearScan()
        assertEquals(initialRevision + 2L, session.documentRevision)
    }

    @Test
    fun discardDefersOwnedResourceCleanupUntilTheLastOperationLeaseEnds() {
        val cleaner = RecordingCleaner()
        val viewModel = PageHarborSessionViewModel(
            DocumentAcquisitionCoordinator(resourceCleaner = cleaner),
        )
        viewModel.installDocumentSessionForTest(ownedSession("leased"))
        val first = requireNotNull(viewModel.acquireDocumentSessionLease())
        val second = requireNotNull(viewModel.acquireDocumentSessionLease())

        viewModel.clearScan()
        assertEquals(emptyList<String>(), cleaner.deletedReferences)

        viewModel.releaseDocumentSessionLease(first)
        assertEquals(emptyList<String>(), cleaner.deletedReferences)

        viewModel.releaseDocumentSessionLease(second)
        viewModel.releaseDocumentSessionLease(second)
        assertEquals(listOf("leased"), cleaner.deletedReferences)
    }

    @Test
    fun viewModelClearDefersOwnedResourceCleanupUntilBlockingOperationReleasesItsLease() {
        val cleaner = RecordingCleaner()
        val viewModel = PageHarborSessionViewModel(
            DocumentAcquisitionCoordinator(resourceCleaner = cleaner),
        )
        viewModel.installDocumentSessionForTest(ownedSession("final"))
        val lease = requireNotNull(viewModel.acquireDocumentSessionLease())
        val store = ViewModelStore().apply { put("session", viewModel) }

        store.clear()
        assertEquals(emptyList<String>(), cleaner.deletedReferences)

        viewModel.releaseDocumentSessionLease(lease)
        assertEquals(listOf("final"), cleaner.deletedReferences)
    }

    @Test
    fun replacementDefersOwnedResourceCleanupUntilTheCapturedSessionLeaseEnds() {
        val cleaner = RecordingCleaner()
        val viewModel = PageHarborSessionViewModel(
            DocumentAcquisitionCoordinator(resourceCleaner = cleaner),
        )
        viewModel.installDocumentSessionForTest(ownedSession("replaced"))
        val lease = requireNotNull(viewModel.acquireDocumentSessionLease())

        viewModel.replaceScannerReferencesForTest(
            scannerState = scanSummary(pageCount = 1),
            scannedPageReferences = listOf("replacement"),
        )
        assertEquals(emptyList<String>(), cleaner.deletedReferences)

        viewModel.releaseDocumentSessionLease(lease)
        assertEquals(listOf("replaced"), cleaner.deletedReferences)
    }

    @Test
    fun viewModelClearCleansRegisteredPendingAcquisitionResources() {
        val cleaner = RecordingCleaner()
        val session = PageHarborSessionViewModel(
            DocumentAcquisitionCoordinator(resourceCleaner = cleaner),
        )
        assertEquals(ScannerRequestMode.INITIAL_SCAN, session.beginScannerRequest())
        assertEquals(
            PendingResourceRegistrationResult.Registered,
            session.registerPendingAcquisitionResources(
                listOf(
                    AcquiredResource(
                        reference = "pending",
                        ownership = DocumentResourceOwnership.RME_OWNED_TEMPORARY,
                        ownedTemporaryFile = OwnedTemporaryFile(
                            path = "/private/rme/pending",
                            rootPath = "/private/rme",
                        ),
                    ),
                ),
            ),
        )
        val store = ViewModelStore()
        store.put("session", session)

        store.clear()

        assertEquals(listOf("pending"), cleaner.deletedReferences)
    }

    @Test
    fun newPagesDefaultToOriginalAndChangingOneDoesNotAffectAnother() {
        val session = completedSession("first", "second")
        val first = session.documentPages[0]
        val second = session.documentPages[1]

        assertEquals(DocumentFilter.ORIGINAL, first.filter)
        assertEquals(DocumentFilter.ORIGINAL, second.filter)
        assertEquals(true, session.setPageFilter(first.id.value, DocumentFilter.GRAYSCALE))
        assertEquals(DocumentFilter.GRAYSCALE, session.documentPages[0].filter)
        assertEquals(DocumentFilter.ORIGINAL, session.documentPages[1].filter)
    }

    @Test
    fun scannerSourceByteMetadataReachesTheSharedSessionAndEnforcesTheLimit() {
        val accepted = PageHarborSessionViewModel()
        accepted.beginScannerRequest()
        accepted.completeScannerReferencesForTest(
            scannerState = scanSummary(pageCount = 1),
            scannedPageReferences = listOf("scanner-page"),
            scannedPageMetadata = listOf(DocumentImageMetadata(sourceByteCount = 1024L)),
        )

        assertEquals(1024L, accepted.documentPages.single().imageMetadata.sourceByteCount)

        val rejected = PageHarborSessionViewModel()
        rejected.beginScannerRequest()
        rejected.completeScannerReferencesForTest(
            scannerState = scanSummary(pageCount = 1),
            scannedPageReferences = listOf("oversized-scanner-page"),
            scannedPageMetadata = listOf(DocumentImageMetadata(sourceByteCount = 64L * 1024L * 1024L + 1L)),
        )

        assertEquals(emptyList<DocumentPage>(), rejected.documentPages)
        assertEquals(DocumentAcquisitionError.SOURCE_TOO_LARGE, rejected.lastAcquisitionError)
    }

    @Test
    fun reorderKeepsTheFilterWithItsStablePageIdentity() {
        val session = completedSession("first", "second", "third")
        val first = session.documentPages[0]
        val second = session.documentPages[1]
        val third = session.documentPages[2]
        session.setPageFilter(second.id.value, DocumentFilter.BLACK_AND_WHITE)

        assertEquals(true, session.reorderPages(listOf(third.id.value, second.id.value, first.id.value)))
        assertEquals(listOf(third.id, second.id, first.id), session.documentPages.map(DocumentPage::id))
        assertEquals(DocumentFilter.BLACK_AND_WHITE, session.documentPages[1].filter)
    }

    @Test
    fun addedPagesDefaultToOriginalWithoutChangingExistingSelections() {
        val session = completedSession("first")
        val existing = session.documentPages.single()
        session.setPageFilter(existing.id.value, DocumentFilter.HIGH_CONTRAST)
        session.beginScannerRequest(ScannerRequestMode.ADD_PAGES)
        session.completeScannerReferencesForTest(
            scanSummary(pageCount = 1),
            scannedPageReferences = listOf("second"),
        )

        assertEquals(listOf(DocumentFilter.HIGH_CONTRAST, DocumentFilter.ORIGINAL),
            session.documentPages.map(DocumentPage::filter))
    }

    @Test
    fun revertingAndInvalidPageIdentifiersAreSafe() {
        val session = completedSession("first")
        val page = session.documentPages.single()
        session.setPageFilter(page.id.value, DocumentFilter.AUTO_ENHANCE)

        assertEquals(true, session.setPageFilter(page.id.value, DocumentFilter.ORIGINAL))
        assertEquals(DocumentFilter.ORIGINAL, session.documentPages.single().filter)
        assertEquals(false, session.setPageFilter(Long.MAX_VALUE, DocumentFilter.GRAYSCALE))
        assertEquals(false, session.reorderPages(emptyList()))
    }

    @Test
    fun recreationRetainsActivePageFilters() {
        val session = completedSession("first")
        val page = session.documentPages.single()
        session.setPageFilter(page.id.value, DocumentFilter.BLACK_AND_WHITE)

        session.resetTransientStateForRecreation()

        assertEquals(DocumentFilter.BLACK_AND_WHITE, session.documentPages.single().filter)
    }

    @Test
    fun recreationKeepsExplicitHomeDestinationWithAnActiveDocument() {
        val session = completedSession("first")
        session.screen = PageHarborScreen.Home

        session.resetTransientStateForRecreation()

        assertEquals(PageHarborScreen.Home, session.screen)
        assertEquals(scanSummary(pageCount = 1), session.scannerState)
        assertEquals(listOf("first"), session.pageReferences())
    }

    @Test
    fun scannerPagesEnterTheSharedSessionAndRotationKeepsIdentity() {
        val session = completedSession("first")
        val page = session.documentPages.single()
        session.ocrUiState = OcrUiState.Success(
            OcrResult(listOf(OcrPageResult(pageIndex = 0, text = "Old orientation"))),
        )

        assertEquals(true, session.rotatePageClockwise(page.id.value))

        assertEquals(page.id, session.documentPages.single().id)
        assertEquals(DocumentSourceCategory.SCAN, session.documentPages.single().sourceCategory)
        assertEquals(DocumentPageRotation.DEGREES_90, session.documentPages.single().rotation)
        assertEquals(OcrUiState.Idle, session.ocrUiState)
    }

    @Test
    fun returningFromOcrKeepsTheActiveScanAndItsOrderedPages() {
        val session = completedSession("first", "second")
        session.ocrUiState = OcrUiState.Success(
            OcrResult(listOf(OcrPageResult(pageIndex = 0, text = "Recognized"))),
        )
        session.screen = PageHarborScreen.OcrResult

        session.returnToScanResult()

        assertEquals(PageHarborScreen.ScanResult, session.screen)
        assertEquals(scanSummary(pageCount = 2), session.scannerState)
        assertEquals(listOf("first", "second"), session.pageReferences())
    }

    @Test
    fun cancelledAddPagesRequestKeepsTheActiveScanUnchanged() {
        val session = completedSession("first", "second")
        session.screen = PageHarborScreen.Home

        assertEquals(ScannerRequestMode.ADD_PAGES, session.beginScannerRequest(ScannerRequestMode.ADD_PAGES))
        session.cancelScannerRequest()

        assertEquals(PageHarborScreen.ScanResult, session.screen)
        assertEquals(scanSummary(pageCount = 2), session.scannerState)
        assertEquals(listOf("first", "second"), session.pageReferences())
    }

    @Test
    fun successfulAddPagesRequestAppendsPagesInOrder() {
        val session = completedSession("first", "second")

        assertEquals(ScannerRequestMode.ADD_PAGES, session.beginScannerRequest(ScannerRequestMode.ADD_PAGES))
        session.completeScannerReferencesForTest(
            scannerState = scanSummary(pageCount = 2),
            scannedPageReferences = listOf("third", "fourth"),
        )

        assertEquals(PageHarborScreen.ScanResult, session.screen)
        assertEquals(scanSummary(pageCount = 4, pdfPageCount = 2), session.scannerState)
        assertEquals(listOf("first", "second", "third", "fourth"), session.pageReferences())
    }

    @Test
    fun twentyPageScanRetainsOrderFiltersAndConfigurationState() {
        val tokens = (1..LEGACY_TEST_PAGE_COUNT).map { "page-$it" }
        val session = completedSession(*tokens.toTypedArray())
        val first = session.documentPages.first()
        val twentieth = session.documentPages.last()

        assertEquals(LEGACY_TEST_PAGE_COUNT, session.documentPages.size)
        assertEquals((0L until LEGACY_TEST_PAGE_COUNT).toList(), session.documentPages.map { it.id.value })
        assertEquals(true, session.setPageFilter(first.id.value, DocumentFilter.GRAYSCALE))
        assertEquals(true, session.setPageFilter(twentieth.id.value, DocumentFilter.HIGH_CONTRAST))
        assertEquals(true, session.reorderPages(session.documentPages.map { it.id.value }.reversed()))

        session.resetTransientStateForRecreation()

        assertEquals(twentieth.id, session.documentPages.first().id)
        assertEquals(DocumentFilter.HIGH_CONTRAST, session.documentPages.first().filter)
        assertEquals(first.id, session.documentPages.last().id)
        assertEquals(DocumentFilter.GRAYSCALE, session.documentPages.last().filter)
        assertEquals(Int.MAX_VALUE - session.documentPages.size, session.remainingPageCapacity())
    }

    @Test
    fun addPagesUsesOnlyTheRemainingSessionCapacity() {
        listOf(10 to 10, 15 to 5, 19 to 1).forEach { (existingCount, addedCount) ->
            val session = completedSession(*pageTokens(existingCount).toTypedArray())

            assertEquals(Int.MAX_VALUE - existingCount, session.remainingPageCapacity())
            assertEquals(ScannerRequestMode.ADD_PAGES, session.beginScannerRequest(ScannerRequestMode.ADD_PAGES))
            session.completeScannerReferencesForTest(
                scannerState = scanSummary(pageCount = addedCount),
                scannedPageReferences = pageTokens(addedCount, startAt = existingCount + 1),
            )

            assertEquals(LEGACY_TEST_PAGE_COUNT, session.documentPages.size)
            assertEquals(LEGACY_TEST_PAGE_COUNT, (session.scannerState as ScannerSpikeState.ResultSummary).jpegPageCount)
        }
    }

    @Test
    fun addPagesRejectsAnExternalResultThatExceedsTheSessionMaximum() {
        val session = completedSession(*pageTokens(19).toTypedArray(), limits = DocumentInputLimits(maxPages = 20))
        val before = session.documentPages

        assertEquals(ScannerRequestMode.ADD_PAGES, session.beginScannerRequest(ScannerRequestMode.ADD_PAGES))
        session.completeScannerReferencesForTest(
            scannerState = scanSummary(pageCount = 2),
            scannedPageReferences = listOf("page-20", "page-21"),
        )

        assertEquals(before, session.documentPages)
        assertEquals(19, (session.scannerState as ScannerSpikeState.ResultSummary).jpegPageCount)
        assertEquals(DocumentAcquisitionError.PAGE_LIMIT_EXCEEDED, session.lastAcquisitionError)
    }

    @Test
    fun addPagesRemainsAvailableAfterTwentyPages() {
        val session = completedSession(*pageTokens(LEGACY_TEST_PAGE_COUNT).toTypedArray())
        val pagesBefore = session.documentPages

        assertEquals(ScannerRequestMode.ADD_PAGES, session.beginScannerRequest(ScannerRequestMode.ADD_PAGES))
        session.completeScannerReferencesForTest(
            scannerState = scanSummary(pageCount = 1),
            scannedPageReferences = listOf("page-21"),
        )
        assertEquals(pagesBefore, session.documentPages.take(20))
        assertEquals(21, session.documentPages.size)
        assertEquals(Int.MAX_VALUE - 21, session.remainingPageCapacity())
    }

    @Test
    fun explicitlyConfiguredAcquisitionLimitIsStillEnforced() {
        val session = PageHarborSessionViewModel(DocumentAcquisitionCoordinator(DocumentInputLimits(maxPages = 20)))

        session.replaceScannerReferencesForTest(
            scannerState = scanSummary(pageCount = LEGACY_TEST_PAGE_COUNT + 1),
            scannedPageReferences = pageTokens(LEGACY_TEST_PAGE_COUNT + 1),
        )

        assertEquals(emptyList<DocumentPage>(), session.documentPages)
        assertEquals(ScannerSpikeState.Error, session.scannerState)
        assertEquals(DocumentAcquisitionError.PAGE_LIMIT_EXCEEDED, session.lastAcquisitionError)
        assertEquals(null, session.scannedPdfUri)
    }

    @Test
    fun cancelledInitialScanDoesNotCreateAnEmptyScanResult() {
        val session = PageHarborSessionViewModel()

        assertEquals(ScannerRequestMode.INITIAL_SCAN, session.beginScannerRequest())
        session.cancelScannerRequest()

        assertEquals(PageHarborScreen.Home, session.screen)
        assertEquals(ScannerSpikeState.Cancelled, session.scannerState)
        assertEquals(emptyList<DocumentPage>(), session.documentPages)
    }

    @Test
    fun repeatedAddPagesCancellationNeverMutatesTheActiveScan() {
        val session = completedSession("first", "second")

        repeat(2) {
            assertEquals(ScannerRequestMode.ADD_PAGES, session.beginScannerRequest(ScannerRequestMode.ADD_PAGES))
            session.cancelScannerRequest()
        }

        assertEquals(scanSummary(pageCount = 2), session.scannerState)
        assertEquals(listOf("first", "second"), session.pageReferences())
    }

    @Test
    fun addPagesRequestWithoutScannerContentKeepsTheActiveScanUnchanged() {
        val session = completedSession("first", "second")

        assertEquals(ScannerRequestMode.ADD_PAGES, session.beginScannerRequest(ScannerRequestMode.ADD_PAGES))
        session.completeScannerRequestWithoutResult()

        assertEquals(PageHarborScreen.ScanResult, session.screen)
        assertEquals(scanSummary(pageCount = 2), session.scannerState)
        assertEquals(listOf("first", "second"), session.pageReferences())
    }

    @Test
    fun returningFromOcrLeavesTheScanUsableForAnotherOcrResult() {
        val session = completedSession("first")
        session.ocrUiState = OcrUiState.Success(
            OcrResult(listOf(OcrPageResult(pageIndex = 0, text = "Recognized"))),
        )
        session.screen = PageHarborScreen.OcrResult

        session.returnToScanResult()
        session.screen = PageHarborScreen.OcrResult

        assertEquals(PageHarborScreen.OcrResult, session.screen)
        assertEquals(listOf("first"), session.pageReferences())
        assertEquals(scanSummary(pageCount = 1), session.scannerState)
    }

    @Test
    fun addPagesErrorDoesNotDestroyTheActiveScan() {
        val session = completedSession("first", "second")

        assertEquals(ScannerRequestMode.ADD_PAGES, session.beginScannerRequest(ScannerRequestMode.ADD_PAGES))
        session.failScannerRequest()

        assertEquals(PageHarborScreen.ScanResult, session.screen)
        assertEquals(scanSummary(pageCount = 2), session.scannerState)
        assertEquals(listOf("first", "second"), session.pageReferences())
    }

    @Test
    fun completedScanIsRetainedOnTheScanResultScreen() {
        val session = PageHarborSessionViewModel()
        val summary = scanSummary(pageCount = 2)

        session.replaceScannerReferencesForTest(summary, scannedPageReferences = pageTokens(2))

        assertEquals(PageHarborScreen.ScanResult, session.screen)
        assertEquals(summary, session.scannerState)
    }

    @Test
    fun completedOcrResultRemainsAvailableAfterRecreationReset() {
        val session = PageHarborSessionViewModel()
        val result = OcrResult(listOf(OcrPageResult(pageIndex = 0, text = "Retained test text")))
        session.replaceScannerReferencesForTest(
            scanSummary(pageCount = 1),
            scannedPageReferences = pageTokens(1),
        )
        session.ocrUiState = OcrUiState.Success(result)
        session.screen = PageHarborScreen.OcrResult

        session.resetTransientStateForRecreation()

        assertEquals(PageHarborScreen.OcrResult, session.screen)
        assertEquals(OcrUiState.Success(result), session.ocrUiState)
    }

    @Test
    fun newScanReplacesOldOcrStateAndRestoresScanResult() {
        val session = PageHarborSessionViewModel()
        session.replaceScannerReferencesForTest(
            scanSummary(pageCount = 1),
            scannedPageReferences = pageTokens(1),
        )
        session.ocrUiState = OcrUiState.Success(
            OcrResult(listOf(OcrPageResult(pageIndex = 0, text = "Old text"))),
        )
        val replacement = scanSummary(pageCount = 3)

        session.replaceScannerReferencesForTest(replacement, scannedPageReferences = pageTokens(3))

        assertEquals(PageHarborScreen.ScanResult, session.screen)
        assertEquals(replacement, session.scannerState)
        assertEquals(OcrUiState.Idle, session.ocrUiState)
        assertEquals(0, session.ocrSelectedPageIndex)
    }

    @Test
    fun discardClearsTheInMemorySession() {
        val session = PageHarborSessionViewModel()
        session.replaceScannerReferencesForTest(
            scanSummary(pageCount = 1),
            scannedPageReferences = pageTokens(1),
        )
        session.ocrUiState = OcrUiState.Success(
            OcrResult(listOf(OcrPageResult(pageIndex = 0, text = "Discarded test text"))),
        )

        session.clearScan()

        assertEquals(PageHarborScreen.Home, session.screen)
        assertEquals(ScannerSpikeState.Idle, session.scannerState)
        assertEquals(emptyList<DocumentPage>(), session.documentPages)
        assertEquals(null, session.scannedPdfUri)
        assertEquals(OcrUiState.Idle, session.ocrUiState)
        assertEquals(0, session.ocrSelectedPageIndex)
    }

    @Test
    fun activeOperationStateResetsWithoutDiscardingTheCompletedScan() {
        val session = PageHarborSessionViewModel()
        val summary = scanSummary(pageCount = 2)
        session.replaceScannerReferencesForTest(summary, scannedPageReferences = pageTokens(2))
        session.ocrUiState = OcrUiState.Recognizing
        session.searchablePdfSaveState = SearchablePdfSaveState.Generating

        session.resetTransientStateForRecreation()

        assertEquals(PageHarborScreen.ScanResult, session.screen)
        assertEquals(summary, session.scannerState)
        assertEquals(OcrUiState.Idle, session.ocrUiState)
        assertEquals(SearchablePdfSaveState.Idle, session.searchablePdfSaveState)
    }

    @Test
    fun selectedOcrPageSurvivesRecreationButNewScanResetsIt() {
        val session = PageHarborSessionViewModel()
        session.replaceScannerReferencesForTest(
            scanSummary(pageCount = 3),
            scannedPageReferences = pageTokens(3),
        )
        session.ocrUiState = OcrUiState.Success(
            OcrResult(
                listOf(
                    OcrPageResult(pageIndex = 0, text = "First"),
                    OcrPageResult(pageIndex = 1, text = "Second"),
                    OcrPageResult(pageIndex = 2, text = "Third"),
                ),
            ),
        )
        session.screen = PageHarborScreen.OcrResult
        session.ocrSelectedPageIndex = 2

        session.resetTransientStateForRecreation()

        assertEquals(PageHarborScreen.OcrResult, session.screen)
        assertEquals(2, session.ocrSelectedPageIndex)

        session.replaceScannerReferencesForTest(
            scanSummary(pageCount = 1),
            scannedPageReferences = pageTokens(1),
        )

        assertEquals(0, session.ocrSelectedPageIndex)
    }

    private fun scanSummary(
        pageCount: Int,
        pdfPageCount: Int? = pageCount,
    ) = ScannerSpikeState.ResultSummary(
        jpegPageCount = pageCount,
        hasPdf = pdfPageCount != null,
        pdfPageCount = pdfPageCount,
    )

    @Test
    fun consecutiveScansAppendToOneThousandPagesAndPreserveExistingEdits() {
        val session = completedSession(*pageTokens(20).toTypedArray())
        val firstId = session.documentPages.first().id.value
        assertEquals(true, session.setPageFilter(firstId, DocumentFilter.GRAYSCALE))
        repeat(49) { batch ->
            assertEquals(ScannerRequestMode.ADD_PAGES, session.beginScannerRequest(ScannerRequestMode.ADD_PAGES))
            session.completeScannerReferencesForTest(
                scannerState = scanSummary(pageCount = 20),
                scannedPageReferences = pageTokens(20, startAt = (batch + 1) * 20 + 1),
            )
        }
        assertEquals(1000, session.documentPages.size)
        assertEquals(1000, session.documentPages.map { it.id }.distinct().size)
        assertEquals(DocumentFilter.GRAYSCALE, session.documentPages.first().filter)
        assertEquals("page-1000", session.documentPages.last().source.reference)
        assertEquals(Int.MAX_VALUE - 1000, session.remainingPageCapacity())
    }

    private fun completedSession(vararg pageTokens: String, limits: DocumentInputLimits = DocumentInputLimits()): PageHarborSessionViewModel =
        PageHarborSessionViewModel(DocumentAcquisitionCoordinator(limits)).also { session ->
            session.replaceScannerReferencesForTest(
                scannerState = scanSummary(pageTokens.size),
                scannedPageReferences = pageTokens.toList(),
            )
        }

    private fun ownedSession(reference: String): DocumentSession = DocumentSession(
        pages = listOf(
            DocumentPage(
                id = DocumentPageId(1L),
                source = DocumentResource(
                    reference = reference,
                    ownership = DocumentResourceOwnership.RME_OWNED_TEMPORARY,
                    ownedTemporaryFile = OwnedTemporaryFile(
                        path = "/private/rme/$reference",
                        rootPath = "/private/rme",
                    ),
                ),
                sourceCategory = DocumentSourceCategory.RENDERED_PDF_PAGE,
            ),
        ),
    )

    private fun librarySession(vararg persistentIds: String): DocumentSession = DocumentSession(
        pages = persistentIds.mapIndexed { index, persistentId ->
            DocumentPage(
                id = DocumentPageId(index.toLong() + 10L),
                source = DocumentResource(
                    reference = "content://library/$persistentId",
                    ownership = DocumentResourceOwnership.USER_OR_EXTERNAL,
                ),
                sourceCategory = DocumentSourceCategory.SELECTED_IMAGE,
                persistentId = persistentId,
            )
        },
        libraryDocument = LibraryDocumentReference("document", "Search result"),
    )

    private fun importSuccess(
        vararg references: String,
        sourceCategory: DocumentSourceCategory = DocumentSourceCategory.SELECTED_IMAGE,
        skippedItems: Int = 0,
    ) = DocumentImportPreparationResult.Success(
        input = org.synapseworks.pageharbor.document.session.DocumentAcquisitionInput(
            pages = references.map { reference ->
                AcquiredDocumentPage(
                    resource = AcquiredResource(reference),
                    sourceCategory = sourceCategory,
                    contentType = "image/jpeg",
                )
            },
        ),
        skippedItems = skippedItems,
    )

    private fun ownedPage(id: Long, reference: String) = DocumentPage(
        id = DocumentPageId(id),
        source = DocumentResource(
            reference = reference,
            ownership = DocumentResourceOwnership.RME_OWNED_TEMPORARY,
            ownedTemporaryFile = OwnedTemporaryFile(
                path = "/private/rme/$reference",
                rootPath = "/private/rme",
            ),
        ),
        sourceCategory = DocumentSourceCategory.RENDERED_PDF_PAGE,
    )

    private fun ownedAcquiredResource(reference: String) = AcquiredResource(
        reference = reference,
        ownership = DocumentResourceOwnership.RME_OWNED_TEMPORARY,
        ownedTemporaryFile = OwnedTemporaryFile(
            path = "/private/rme/$reference",
            rootPath = "/private/rme",
        ),
    )

    private fun pageTokens(count: Int, startAt: Int = 1): List<String> =
        (startAt until startAt + count).map { "page-$it" }

    private fun PageHarborSessionViewModel.pageReferences(): List<String> =
        documentPages.map { page -> page.source.reference }

    private class RecordingCleaner : DocumentResourceCleaner {
        val deletedReferences = mutableListOf<String>()

        override fun delete(resource: DocumentResource) {
            deletedReferences += resource.reference
        }
    }
}
