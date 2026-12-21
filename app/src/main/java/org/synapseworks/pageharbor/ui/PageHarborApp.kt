package org.synapseworks.pageharbor.ui

import org.synapseworks.pageharbor.document.PdfQuality
import org.synapseworks.pageharbor.privacy.R as PrivacyR
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import org.synapseworks.pageharbor.image.ManualImageAdjustments
import org.synapseworks.pageharbor.document.batch.SelectedPageBatchEditor
import androidx.compose.material3.SnackbarHostState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.net.Uri
import android.os.SystemClock
import org.synapseworks.pageharbor.BuildConfig
import org.synapseworks.pageharbor.R
import org.synapseworks.pageharbor.document.PageExportResult
import org.synapseworks.pageharbor.document.importing.DocumentImportError
import org.synapseworks.pageharbor.document.importing.DocumentImportUiState
import org.synapseworks.pageharbor.document.PageExportState
import org.synapseworks.pageharbor.document.PdfExportResult
import org.synapseworks.pageharbor.document.PdfSaveState
import org.synapseworks.pageharbor.document.PdfShareError
import org.synapseworks.pageharbor.document.PdfShareState
import org.synapseworks.pageharbor.document.searchablepdf.SearchablePdfSaveError
import org.synapseworks.pageharbor.document.searchablepdf.SearchablePdfSaveState
import org.synapseworks.pageharbor.document.session.DocumentPage
import org.synapseworks.pageharbor.document.session.LibraryDocumentReference
import org.synapseworks.pageharbor.document.targetsize.TargetSizeCustomUnit
import org.synapseworks.pageharbor.document.targetsize.TargetSizePreset
import org.synapseworks.pageharbor.document.targetsize.TargetSizeWorkflowState
import org.synapseworks.pageharbor.document.cardcopy.CardCopyAlignment
import org.synapseworks.pageharbor.document.cardcopy.CardCopyLayout
import org.synapseworks.pageharbor.document.cardcopy.CardCopyPageSize
import org.synapseworks.pageharbor.document.cardcopy.CardCopySide
import org.synapseworks.pageharbor.document.cardcopy.CardCopySpacing
import org.synapseworks.pageharbor.document.cardcopy.CardCopyWorkflowState
import org.synapseworks.pageharbor.document.sharesafe.ShareSafeCopyWorkflowState
import org.synapseworks.pageharbor.document.sharesafe.ShareSafeRecipe
import org.synapseworks.pageharbor.document.sharesafe.ShareSafeWatermarkOpacity
import org.synapseworks.pageharbor.document.sharesafe.ShareSafeWatermarkPlacement
import org.synapseworks.pageharbor.document.redaction.RedactionBounds
import org.synapseworks.pageharbor.document.redaction.RedactionRegionId
import org.synapseworks.pageharbor.scanner.ScannerSpikeState
import org.synapseworks.pageharbor.image.DocumentFilter
import org.synapseworks.pageharbor.ocr.OcrUiState
import org.synapseworks.pageharbor.ocr.OcrModelState
import org.synapseworks.pageharbor.ocr.OcrOperationSelection
import org.synapseworks.pageharbor.ocr.OcrScript
import org.synapseworks.pageharbor.ocr.OcrScriptRecommendation
import org.synapseworks.pageharbor.ocr.OcrScriptSelection
import org.synapseworks.pageharbor.ocr.review.OcrReviewUiState
import org.synapseworks.pageharbor.ocr.batch.OcrBatchMode
import org.synapseworks.pageharbor.ocr.batch.OcrBatchUiState
import org.synapseworks.pageharbor.library.LibrarySortOrder
import org.synapseworks.pageharbor.library.LibraryOcrStatus
import org.synapseworks.pageharbor.library.LibraryUiState
import org.synapseworks.pageharbor.security.AppLockAuthenticatedChangeResult
import org.synapseworks.pageharbor.security.AppLockAuthenticationAvailability
import org.synapseworks.pageharbor.security.AppLockSetupResult
import org.synapseworks.pageharbor.security.AppLockState
import org.synapseworks.pageharbor.security.AutoLockTimeout
import org.synapseworks.pageharbor.ui.home.LibraryHomeScreen
import org.synapseworks.pageharbor.ui.home.LibraryDestination
import org.synapseworks.pageharbor.ui.home.OcrResultScreen
import org.synapseworks.pageharbor.ui.home.ScanResultScreen
import org.synapseworks.pageharbor.ui.portability.BackupEncryptionUiState
import org.synapseworks.pageharbor.ui.portability.BackupReminderScreen
import org.synapseworks.pageharbor.ui.portability.BackupRestoreScreen
import org.synapseworks.pageharbor.ui.portability.MigrationCompletionScreen
import org.synapseworks.pageharbor.ui.portability.MigrationIssuesScreen
import org.synapseworks.pageharbor.ui.portability.MigrationPreviewScreen
import org.synapseworks.pageharbor.ui.portability.MigrationProgressScreen
import org.synapseworks.pageharbor.ui.portability.MoveFromScannerScreen
import org.synapseworks.pageharbor.ui.portability.MoveToNewPhoneScreen
import org.synapseworks.pageharbor.ui.portability.PortabilityCallbacks
import org.synapseworks.pageharbor.ui.portability.PortabilityOperationScreen
import org.synapseworks.pageharbor.ui.portability.PortabilityWorkflowState
import org.synapseworks.pageharbor.ui.portability.RestorePasswordScreen
import org.synapseworks.pageharbor.ui.portability.RestorePreviewScreen
import org.synapseworks.pageharbor.ui.security.AppLockSettingsScreen
import org.synapseworks.pageharbor.ui.ocr.OcrLanguageSettingsScreen
import org.synapseworks.pageharbor.ui.ocr.OcrOperationDialog
import org.synapseworks.pageharbor.ui.ocr.OcrReviewScreen
import org.synapseworks.pageharbor.ui.ocr.OcrBatchSetupDialog
import org.synapseworks.pageharbor.ui.ocr.OcrBatchStatusDialog
import org.synapseworks.pageharbor.ui.theme.PageHarborTheme
import org.synapseworks.pageharbor.ui.targetsize.FitUploadLimitScreen
import org.synapseworks.pageharbor.ui.cardcopy.CardCopyScreen
import org.synapseworks.pageharbor.ui.sharesafe.ShareSafeCopyScreen
import org.synapseworks.pageharbor.ui.flow.DocumentToolOperation
import org.synapseworks.pageharbor.ui.flow.ToolInputCardinality
import org.synapseworks.pageharbor.ui.flow.ToolInvocationContext
import org.synapseworks.pageharbor.ui.flow.ToolInvocationSource

@Composable
fun PageHarborApp(
    screen: PageHarborScreen = PageHarborScreen.Home,
    onScreenChange: (PageHarborScreen) -> Unit = {},
    autoNavigateToScanResult: Boolean = true,
    scannerSpikeState: ScannerSpikeState = ScannerSpikeState.Idle,
    pdfSaveState: PdfSaveState = PdfSaveState.Idle,
    pdfShareState: PdfShareState = PdfShareState.Idle,
    pageExportState: PageExportState = PageExportState.Idle,
    ocrUiState: OcrUiState = OcrUiState.Idle,
    ocrSelectedPageIndex: Int = 0,
    scannedPageUris: List<Uri> = emptyList(),
    documentPages: List<DocumentPage> = emptyList(),
    libraryDocument: LibraryDocumentReference? = null,
    openedPageRequestId: Long = 0L,
    openedPagePersistentId: String? = null,
    importUiState: DocumentImportUiState = DocumentImportUiState.Idle,
    libraryUiState: LibraryUiState = LibraryUiState(),
    libraryHasDocuments: Boolean = true,
    libraryThumbnailUri: (String?) -> Uri? = { null },
    onOpenQrScanner: () -> Unit = {},
    onOpenBusinessCard: () -> Unit = {},
    onOpenReceipt: () -> Unit = {},
    onOpenTable: () -> Unit = {},
    onOpenForms: () -> Unit = {},
    onOpenText: () -> Unit = {},
    onOpenPptx: () -> Unit = {},
    onOpenIntegrity: () -> Unit = {},
    onOpenPhoto: (Int) -> Unit = {},
    onOpenAssistance: () -> Unit = {},
    onOpenTranslation: () -> Unit = {},
    onOpenDocx: () -> Unit = {},
    onOpenWorkflows: () -> Unit = {},
    onOpenRecycleBin: () -> Unit = {},
    onOpenPacket: () -> Unit = {},
    onOpenLibraryOrganization: () -> Unit = {},
    onLibraryQueryChange: (String) -> Unit = {},
    onLibraryFolderSelected: (String?) -> Unit = {},
    onLibrarySortOrderChange: (LibrarySortOrder) -> Unit = {},
    onOpenLibraryDocument: (String, String?) -> Unit = { _, _ -> },
    onLoadMoreLibrarySearchResults: () -> Unit = {},
    onRequestSmartName: (String) -> Unit = {},
    onRenameLibraryDocument: (String, String) -> Unit = { _, _ -> },
    onMoveLibraryDocument: (String, String?) -> Unit = { _, _ -> },
    onDeleteLibraryDocument: (String) -> Unit = {},
    onMergeLibraryDocuments: (List<String>, String) -> Unit = { _, _ -> },
    ocrBatchState: OcrBatchUiState = OcrBatchUiState.Hidden,
    onOpenOcrBatch: (List<String>) -> Unit = {},
    onOcrBatchModeChange: (OcrBatchMode) -> Unit = {},
    onStartOcrBatch: ((OcrOperationSelection, Boolean) -> Unit)? = null,
    onCancelOcrBatch: () -> Unit = {},
    onRetryOcrBatch: () -> Unit = {},
    onDismissOcrBatch: () -> Unit = {},
    onCreateLibraryFolder: (String) -> Unit = {},
    onRenameLibraryFolder: (String, String) -> Unit = { _, _ -> },
    onDeleteLibraryFolder: (String) -> Unit = {},
    onConsumeLibraryAction: () -> Unit = {},
    onPageFilterChange: (Long, DocumentFilter) -> Unit = { _, _ -> },
    onPageAdjustmentsChange: (DocumentPage, ManualImageAdjustments) -> Unit = { _, _ -> },
    batchEditor: SelectedPageBatchEditor? = null,
    documentRevision: Long = 0,
    documentOwnerToken: String = "",
    onReviewedShadowGlare: (DocumentPage, DocumentFilter, Long) -> Boolean = { _, _, _ -> false },
    onReviewedWhitening: (DocumentPage, DocumentFilter, Long) -> Boolean = { _, _, _ -> false },
    onReviewedBleedThrough: (DocumentPage, DocumentFilter, Long, String) -> Boolean = { _, _, _, _ -> false },
    onReviewedCreaseStain: (DocumentPage, DocumentFilter, Long, String) -> Boolean = { _, _, _, _ -> false },
    onReviewedMoire: (DocumentPage, DocumentFilter, Long, String) -> Boolean = { _, _, _, _ -> false },
    onBookSplit: (Int) -> Unit = {},
    onCurvature: (Int) -> Unit = {},
    onImportCrop: (Int) -> Unit = {},
    onObjectRemoval: (Int) -> Unit = {},
    onFingerRemoval: (Int) -> Unit = {},
    onCollage: () -> Unit = {},
    annotationEditor: org.synapseworks.pageharbor.document.annotation.AnnotationEditorViewModel? = null,
    onOpenAnnotations: (DocumentPage)->Unit = {},
    onAnnotationsApply: (DocumentPage,Long,String,org.synapseworks.pageharbor.document.annotation.AnnotationLayer)->Boolean = {_,_,_,_->false},
    historyState: org.synapseworks.pageharbor.document.history.HistoryUiState = org.synapseworks.pageharbor.document.history.HistoryUiState(),
    onDocumentUndo: () -> Unit = {},
    onDocumentRedo: () -> Unit = {},
    onPageRotate: (Long) -> Unit = {},
    onPageMove: (Long, Int) -> Unit = { _, _ -> },
    onPageRemove: (Long) -> Unit = {},
    onSaveToLibrary: (String) -> Unit = {},
    draftRecoveryEnabled: Boolean? = null,
    onToggleDraftRecovery: () -> Unit = {},
    onExtractLibraryPages: (Set<String>, String, Boolean) -> Unit = { _, _, _ -> },
    onOcrSelectedPageChange: (Int) -> Unit = {},
    searchablePdfSaveState: SearchablePdfSaveState = SearchablePdfSaveState.Idle,
    onScanDocument: () -> Unit = {},
    onManualScan: () -> Unit = {},
    onAddGooglePages: () -> Unit = {},
    onAddCameraPages: () -> Unit = {},
    onAddFiles: () -> Unit = {},
    cleanSavedDocument: Boolean = false,
    onImportFiles: () -> Unit = {},
    onCancelImport: () -> Unit = {},
    onExportWithQuality: (PdfQuality) -> Unit = {},
    onSavePdf: () -> Unit = {},
    onSaveSearchablePdf: () -> Unit = {},
    onSaveSearchablePdfWithLanguage: ((OcrOperationSelection, Boolean) -> Unit)? = null,
    onSharePdf: () -> Unit = {},
    onShareWithSync: (() -> Unit)? = null,
    onPasswordPdfExport: () -> Unit = {},
    onLocalPdfTools: () -> Unit = {},
    targetSizeWorkflowState: TargetSizeWorkflowState = TargetSizeWorkflowState.Hidden,
    onOpenFitUploadLimit: () -> Unit = {},
    onFitLimitPresetSelected: (TargetSizePreset) -> Unit = {},
    onFitLimitCustomSelected: () -> Unit = {},
    onFitLimitCustomTextChanged: (String) -> Unit = {},
    onFitLimitCustomUnitChanged: (TargetSizeCustomUnit) -> Unit = {},
    onFitLimitPrepare: () -> Unit = {},
    onFitLimitCancel: () -> Unit = {},
    onFitLimitUseAlternative: () -> Unit = {},
    onFitLimitChange: () -> Unit = {},
    onFitLimitSave: () -> Unit = {},
    onFitLimitShare: () -> Unit = {},
    onFitLimitRetry: () -> Unit = {},
    onFitLimitClose: () -> Unit = {},
    cardCopyWorkflowState: CardCopyWorkflowState = CardCopyWorkflowState.Hidden,
    onOpenCardCopy: () -> Unit = {},
    onCardCopyScan: (CardCopySide) -> Unit = {},
    onCardCopyCapture: (CardCopySide, org.synapseworks.pageharbor.document.cardcopy.CardCopyShutter) -> Unit = { _, _ -> },
    onCancelCardCamera: () -> Unit = {},
    onCardCopyImport: (CardCopySide) -> Unit = {},
    onCardCopyContinueReview: () -> Unit = {},
    onCardCopyRotate: (CardCopySide, Boolean) -> Unit = { _, _ -> },
    onCardCopyRemove: (CardCopySide) -> Unit = {},
    onCardCopySwap: () -> Unit = {},
    onCardCopyContinueLayout: () -> Unit = {},
    onCardCopyPageSize: (CardCopyPageSize) -> Unit = {},
    onCardCopyLayout: (CardCopyLayout) -> Unit = {},
    onCardCopySpacing: (CardCopySpacing) -> Unit = {},
    onCardCopyAlignment: (CardCopyAlignment) -> Unit = {},
    onCardCopyShowPreview: () -> Unit = {},
    onCardCopyPrepare: () -> Unit = {},
    onCardCopySave: () -> Unit = {},
    onCardCopyShare: () -> Unit = {},
    onCardCopyRetry: () -> Unit = {},
    onCardCopyBack: () -> Unit = {},
    onCardCopyOpenRedaction: (CardCopySide) -> Unit = {},
    onCardCopyAddRedaction: (RedactionBounds) -> Unit = {},
    onCardCopySelectRedaction: (RedactionRegionId) -> Unit = {},
    onCardCopyUpdateRedaction: (RedactionRegionId, RedactionBounds) -> Unit = { _, _ -> },
    onCardCopyDeleteRedaction: () -> Unit = {},
    onCardCopyUndoRedaction: () -> Unit = {},
    onCardCopyRedoRedaction: () -> Unit = {},
    onCardCopyApplyRedactions: () -> Unit = {},
    shareSafeWorkflowState: ShareSafeCopyWorkflowState = ShareSafeCopyWorkflowState.Hidden,
    onOpenShareSafeCopy: () -> Unit = {},
    onSearchRedact: (String) -> Unit = {},
    searchWorkflow: org.synapseworks.pageharbor.document.sharesafe.ShareSafeCopyWorkflowViewModel? = null,
    onShareSafeRecipe: (ShareSafeRecipe) -> Unit = {},
    onShareSafePage: (Int) -> Unit = {},
    onShareSafeAddRedaction: () -> Unit = {},
    onShareSafeSelectRedaction: (RedactionRegionId) -> Unit = {},
    onShareSafeUpdateRedaction: (RedactionBounds) -> Unit = {},
    onShareSafeDeleteRedaction: () -> Unit = {},
    onShareSafeWatermarkEnabled: (Boolean) -> Unit = {},
    onShareSafePurpose: (String) -> Unit = {},
    onShareSafeDateEnabled: (Boolean) -> Unit = {},
    onShareSafeDate: (String) -> Unit = {},
    onShareSafePlacement: (ShareSafeWatermarkPlacement) -> Unit = {},
    onShareSafeOpacity: (ShareSafeWatermarkOpacity) -> Unit = {},
    onShareSafeTargetEnabled: (Boolean) -> Unit = {},
    onShareSafeTargetBytes: (Long) -> Unit = {},
    onShareSafeNext: () -> Unit = {},
    onShareSafePrepare: () -> Unit = {},
    onShareSafeSave: () -> Unit = {},
    onShareSafeShare: () -> Unit = {},
    onShareSafeRetry: () -> Unit = {},
    onShareSafeBack: () -> Unit = {},
    onCardCopyContinueShareSafe: () -> Unit = {},
    onExportPages: () -> Unit = {},
    onRecognizeText: () -> Unit = {},
    onRecognizeTextWithLanguage: ((OcrOperationSelection, Boolean) -> Unit)? = null,
    onClearRecognizedText: () -> Unit = {},
    onCopyRecognizedText: ((String) -> Unit)? = null,
    ocrReviewState: OcrReviewUiState = OcrReviewUiState(),
    onOpenOcrReview: () -> Unit = {},
    onCloseOcrReview: () -> Unit = {},
    onOcrReviewBeginEdit: () -> Unit = {},
    onOcrReviewDraftChange: (String) -> Unit = {},
    onOcrReviewSave: () -> Unit = {},
    onOcrReviewCancelEdit: () -> Unit = {},
    onOcrReviewRevert: () -> Unit = {},
    onOcrReviewPageSelected: (String) -> Unit = {},
    onOcrReviewRerunPage: ((OcrOperationSelection, Boolean) -> Unit)? = null,
    onOcrReviewRerunDocument: ((OcrOperationSelection, Boolean) -> Unit)? = null,
    onOcrReviewCancelRerun: () -> Unit = {},
    onViewSourceCode: () -> Unit = {},
    onRateRme: () -> Unit = {},
    onSuggestFeature: () -> Unit = {},
    onShareRme: () -> Unit = {},
    ocrDefaultSelection: OcrScriptSelection = OcrScriptSelection.Automatic,
    ocrRecommendation: OcrScriptRecommendation = OcrScriptRecommendation(
        OcrScript.LATIN,
        OcrScriptRecommendation.Basis.LATIN_FALLBACK,
    ),
    ocrModelStates: Map<OcrScript, OcrModelState> = emptyMap(),
    onOcrDefaultSelectionChanged: (OcrScriptSelection) -> Unit = {},
    onOcrInstallRequested: (OcrScript) -> Unit = {},
    onOcrModelRefreshRequested: () -> Unit = {},
    appLockState: AppLockState? = null,
    appLockAuthenticationAvailability: AppLockAuthenticationAvailability =
        AppLockAuthenticationAvailability.UNSUPPORTED,
    onSetupAppLock: (AutoLockTimeout) -> AppLockSetupResult =
        { AppLockSetupResult.StorageUnavailable },
    onAppLockTimeoutChange: (AutoLockTimeout) -> AppLockAuthenticatedChangeResult =
        { AppLockAuthenticatedChangeResult.STORAGE_UNAVAILABLE },
    onDisableAppLock: () -> AppLockAuthenticatedChangeResult =
        { AppLockAuthenticatedChangeResult.STORAGE_UNAVAILABLE },
    onLockAppNow: () -> Unit = {},
    onOpenDeviceSecuritySettings: () -> Unit = {},
    portabilityState: PortabilityWorkflowState = PortabilityWorkflowState.Hidden,
    portabilityCallbacks: PortabilityCallbacks = PortabilityCallbacks(),
    onReviewUiBusyChanged: (Boolean) -> Unit = {},
    documentsDestinationRequestId: Long = 0L,
    onClearScanResult: () -> Unit = {},
    onExitApp: () -> Unit = {},
    exitBackClock: () -> Long = SystemClock::elapsedRealtime,
    exitBackTimeoutMillis: Long = DoubleBackExitController.DEFAULT_TIMEOUT_MILLIS,
    darkTheme: Boolean = isSystemInDarkTheme(),
) {
    PageHarborTheme(darkTheme = darkTheme) {
        var currentScreen by rememberSaveable { mutableStateOf(screen) }
        // Keep only indices and stable page identity across screen transitions, never document data.
        val homeGrid = rememberLazyGridState()
        val documentGrid = rememberLazyGridState()
        var selectedPageId by rememberSaveable(documentOwnerToken, openedPageRequestId, documentPages.isEmpty()) {
            mutableStateOf<Long?>(null)
        }
        val snackbarHostState = remember { SnackbarHostState() }
        val coroutineScope = rememberCoroutineScope()
        val context = LocalContext.current
        val copiedMessage = stringResource(R.string.ocr_copied_message)
        var showPrivacyInfo by remember { mutableStateOf(false) }
        var showAbout by remember { mutableStateOf(false) }
        var showAppLockSettings by remember { mutableStateOf(false) }
        var showOcrLanguageSettings by rememberSaveable { mutableStateOf(false) }
        var ocrOperationPrompt by rememberSaveable { mutableStateOf<OcrOperationPrompt?>(null) }
        var libraryTransientUiBusy by remember { mutableStateOf(false) }
        var libraryDestinationIndex by rememberSaveable {
            mutableIntStateOf(LibraryDestination.Home.ordinal)
        }
        val libraryDestination = LibraryDestination.entries[libraryDestinationIndex]
        var pendingToolInvocation by rememberSaveable {
            mutableStateOf<ToolInvocationContext?>(null)
        }
        var pendingToolImport by rememberSaveable {
            mutableStateOf<ToolInvocationContext?>(null)
        }
        var pageToolsRequestId by rememberSaveable { mutableLongStateOf(0L) }
        var backupEncryption by remember { mutableStateOf(BackupEncryptionUiState()) }
        val scanCancelledMessage = stringResource(R.string.home_scan_cancelled)
        val scannerErrorMessage = stringResource(PrivacyR.string.home_scanner_error)
        val pdfCancelledMessage = stringResource(R.string.editor_export_cancelled)
        val pdfSourceMissingMessage = stringResource(R.string.pdf_save_source_missing)
        val sourceTooLargeMessage = stringResource(R.string.document_source_too_large)
        val pdfDestinationUnavailableMessage = stringResource(R.string.pdf_save_destination_unavailable)
        val pdfWriteFailedMessage = stringResource(R.string.pdf_save_failed)
        val pdfSavedMessage = stringResource(R.string.pdf_save_success)
        val searchablePdfNoPagesMessage = stringResource(R.string.searchable_pdf_error_no_pages)
        val searchablePdfPreparationFailedMessage = stringResource(R.string.searchable_pdf_error_preparation_failed)
        val searchablePdfDestinationUnavailableMessage =
            stringResource(R.string.searchable_pdf_error_destination_unavailable)
        val searchablePdfWriteFailedMessage = stringResource(R.string.searchable_pdf_error_write_failed)
        val searchablePdfSavedMessage = stringResource(R.string.searchable_pdf_save_success)
        val searchablePdfCancelledMessage = stringResource(R.string.searchable_pdf_cancelled)
        val pdfShareNoPdfMessage = stringResource(R.string.pdf_share_no_pdf)
        val pdfShareTargetUnavailableMessage = stringResource(R.string.pdf_share_target_unavailable)
        val pdfShareInvalidUriMessage = stringResource(R.string.pdf_share_invalid_uri)
        val pdfShareFailedMessage = stringResource(R.string.pdf_share_failed)
        val pageExportSourceMissingMessage = stringResource(R.string.page_export_source_missing)
        val pageExportDestinationUnavailableMessage =
            stringResource(R.string.page_export_destination_unavailable)
        val pageExportFailedMessage = stringResource(R.string.page_export_failed)
        val pageExportCompletedMessage = stringResource(R.string.page_export_success)
        val pageExportCancelledMessage = stringResource(R.string.page_export_cancelled)
        val ocrNoPagesMessage = stringResource(R.string.ocr_error_no_pages)
        val ocrAllPagesFailedMessage = stringResource(R.string.ocr_error_all_pages_failed)
        val ocrUnexpectedErrorMessage = stringResource(R.string.ocr_error_unexpected)
        val importCancelledMessage = stringResource(R.string.import_cancelled)
        val importUnsupportedMessage = stringResource(R.string.import_error_unsupported)
        val importUnreadableMessage = stringResource(R.string.import_error_unreadable)
        val importInvalidImageMessage = stringResource(R.string.import_error_invalid_image)
        val importPdfUnreadableMessage = stringResource(R.string.import_error_pdf_unreadable)
        val importLimitMessage = stringResource(R.string.import_error_page_limit)
        val importTooLargeMessage = stringResource(R.string.import_error_too_large)
        val importTemporaryFileMessage = stringResource(R.string.import_error_temporary_file)
    val importStorageMessage = stringResource(R.string.import_error_storage)
    val importMemoryMessage = stringResource(R.string.import_error_memory)
        val importBusyMessage = stringResource(R.string.import_error_busy)
        val importInterruptedMessage = stringResource(R.string.import_error_interrupted)
        val toolDocumentOpenFailedMessage = stringResource(R.string.tool_document_open_failed)
        val exitBackHintMessage = stringResource(R.string.exit_back_hint)
        val exitController = remember(exitBackClock, exitBackTimeoutMillis) {
            DoubleBackExitController(exitBackClock, exitBackTimeoutMillis)
        }

        suspend fun showTransientFeedback(message: String) {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }

        fun navigateTo(target: PageHarborScreen) {
            exitController.reset()
            currentScreen = target
            onScreenChange(target)
        }

        fun continueDocumentTool(
            invocation: ToolInvocationContext,
            documentId: String?,
        ) {
            when (invocation.operation) {
                DocumentToolOperation.EXTRACT_TEXT -> {
                    val existingOcr = documentId?.let { id ->
                        libraryUiState.recentDocuments
                            .firstOrNull { it.id == id }
                            ?.ocrStatus
                            ?.let { it != LibraryOcrStatus.NOT_INDEXED }
                    } ?: false
                    if (existingOcr) {
                        onOpenOcrReview()
                    } else if (onRecognizeTextWithLanguage != null) {
                        ocrOperationPrompt = OcrOperationPrompt.RECOGNIZE_TEXT
                    } else {
                        onRecognizeText()
                    }
                }
                DocumentToolOperation.SPLIT_EXTRACT -> pageToolsRequestId += 1L
                DocumentToolOperation.FIT_UPLOAD_LIMIT -> {
                    if (invocation.source == ToolInvocationSource.TOOLS_SCREEN) {
                        navigateTo(PageHarborScreen.Home)
                    }
                    onOpenFitUploadLimit()
                }
                DocumentToolOperation.SHARE_SAFE_COPY -> {
                    if (invocation.source == ToolInvocationSource.TOOLS_SCREEN) {
                        navigateTo(PageHarborScreen.Home)
                    }
                    onOpenShareSafeCopy()
                }
                DocumentToolOperation.MERGE -> Unit
            }
        }

        fun handleTopLevelBack() {
            when (exitController.onBack()) {
                DoubleBackExitController.Result.ShowHint -> coroutineScope.launch {
                    showTransientFeedback(exitBackHintMessage)
                }

                DoubleBackExitController.Result.Exit -> onExitApp()
            }
        }

        LaunchedEffect(screen) {
            currentScreen = screen
        }

        LaunchedEffect(
            pendingToolInvocation,
            libraryDocument?.documentId,
            currentScreen,
            libraryUiState.recentDocuments,
        ) {
            val invocation = pendingToolInvocation ?: return@LaunchedEffect
            val documentId = invocation.documentIds.singleOrNull() ?: run {
                pendingToolInvocation = null
                return@LaunchedEffect
            }
            if (currentScreen != PageHarborScreen.ScanResult ||
                libraryDocument?.documentId != documentId
            ) {
                onOpenLibraryDocument(documentId, null)
                delay(TOOL_DOCUMENT_OPEN_TIMEOUT_MILLIS)
                if (pendingToolInvocation == invocation &&
                    (currentScreen != PageHarborScreen.ScanResult ||
                        libraryDocument?.documentId != documentId)
                ) {
                    pendingToolInvocation = null
                    showTransientFeedback(toolDocumentOpenFailedMessage)
                }
                return@LaunchedEffect
            }
            pendingToolInvocation = null
            continueDocumentTool(invocation, documentId)
        }

        LaunchedEffect(
            showPrivacyInfo,
            showAbout,
            showAppLockSettings,
            showOcrLanguageSettings,
            ocrOperationPrompt,
            libraryTransientUiBusy,
            ocrReviewState.active,
            targetSizeWorkflowState,
            cardCopyWorkflowState,
            shareSafeWorkflowState,
        ) {
            val isBusy = showPrivacyInfo || showAbout || showAppLockSettings ||
                showOcrLanguageSettings || ocrOperationPrompt != null ||
                libraryTransientUiBusy || ocrReviewState.active ||
                targetSizeWorkflowState != TargetSizeWorkflowState.Hidden ||
                cardCopyWorkflowState != CardCopyWorkflowState.Hidden
                || shareSafeWorkflowState != ShareSafeCopyWorkflowState.Hidden
            onReviewUiBusyChanged(isBusy)
            if (isBusy) exitController.reset()
        }

        LaunchedEffect(portabilityState) {
            if (portabilityState !is PortabilityWorkflowState.BackupRestore) {
                backupEncryption = BackupEncryptionUiState()
            }
        }

        BackHandler(enabled = showAppLockSettings) { showAppLockSettings = false }
        BackHandler(enabled = showOcrLanguageSettings) { showOcrLanguageSettings = false }
        BackHandler(enabled = portabilityState !is PortabilityWorkflowState.Hidden) {
            portabilityCallbacks.onBack()
        }

        BackHandler(
            enabled = currentScreen == PageHarborScreen.OcrResult &&
                ocrUiState is OcrUiState.Success,
        ) {
            navigateTo(PageHarborScreen.ScanResult)
        }

        BackHandler(
            enabled = currentScreen == PageHarborScreen.ScanResult &&
                scannerSpikeState is ScannerSpikeState.ResultSummary,
        ) {
            navigateTo(PageHarborScreen.Home)
        }

        when {
        portabilityState is PortabilityWorkflowState.MigrationSource -> MoveFromScannerScreen(
            selectedSource = portabilityState.selectedSource,
            actionsEnabled = portabilityState.actionsEnabled,
            onSourceSelected = portabilityCallbacks.onMigrationSourceSelected,
            onSelectFiles = portabilityCallbacks.onSelectMigrationFiles,
            onSelectFolder = portabilityCallbacks.onSelectMigrationFolder,
            onBack = portabilityCallbacks.onBack,
        )
        portabilityState is PortabilityWorkflowState.MigrationPreview -> MigrationPreviewScreen(
            preview = portabilityState.preview,
            importEnabled = portabilityState.importEnabled,
            showAllReviewItems = portabilityState.showAllReviewItems,
            onReview = portabilityCallbacks.onReviewMigration,
            onDuplicateDecision = portabilityCallbacks.onMigrationDuplicateDecision,
            onImport = portabilityCallbacks.onImportMigration,
            onCancel = portabilityCallbacks.onCancelMigration,
            onBack = portabilityCallbacks.onBack,
        )
        portabilityState is PortabilityWorkflowState.MigrationProgress -> MigrationProgressScreen(
            progress = portabilityState.progress,
            onCancelSafely = portabilityCallbacks.onCancelMigration,
            onBack = portabilityCallbacks.onBack,
        )
        portabilityState is PortabilityWorkflowState.MigrationComplete -> {
            if (portabilityState.showIssues) {
                MigrationIssuesScreen(
                    issues = portabilityState.report.issues,
                    onRetryFailedItems = portabilityCallbacks.onRetryMigration,
                    onDone = portabilityCallbacks.onBack,
                    onBack = portabilityCallbacks.onViewMigrationIssues,
                )
            } else {
                MigrationCompletionScreen(
                    report = portabilityState.report,
                    onViewDocuments = portabilityCallbacks.onViewMigratedDocuments,
                    onViewIssues = portabilityCallbacks.onViewMigrationIssues,
                    onRetryFailedItems = portabilityCallbacks.onRetryMigration,
                    onDone = portabilityCallbacks.onBack,
                    onBack = portabilityCallbacks.onBack,
                )
            }
        }
        portabilityState is PortabilityWorkflowState.BackupRestore -> BackupRestoreScreen(
            status = portabilityState.status,
            encryption = backupEncryption,
            actionsEnabled = portabilityState.actionsEnabled,
            hasLibraryDocuments = libraryHasDocuments,
            onEncryptionEnabledChange = { enabled ->
                backupEncryption = if (enabled) {
                    backupEncryption.copy(enabled = true, validationMessage = null)
                } else {
                    BackupEncryptionUiState()
                }
            },
            onPasswordChange = { value ->
                backupEncryption = backupEncryption.copy(password = value, validationMessage = null)
            },
            onConfirmationChange = { value ->
                backupEncryption = backupEncryption.copy(
                    confirmation = value,
                    validationMessage = null,
                )
            },
            onBackupNow = {
                val password = backupEncryption.password.takeIf { backupEncryption.enabled }
                    ?.toCharArray()
                try {
                    portabilityCallbacks.onCreateBackup(backupEncryption.enabled, password)
                } finally {
                    password?.fill('\u0000')
                    backupEncryption = BackupEncryptionUiState()
                }
            },
            onRestoreBackup = portabilityCallbacks.onSelectRestoreBackup,
            onExportLibrary = portabilityCallbacks.onExportLibrary,
            onBack = portabilityCallbacks.onBack,
        )
        portabilityState is PortabilityWorkflowState.BackupReminder -> BackupReminderScreen(
            documentCount = portabilityState.documentCount,
            pageCount = portabilityState.pageCount,
            onBackupNow = portabilityCallbacks.onBackupReminderNow,
            onNotNow = portabilityCallbacks.onBackupReminderNotNow,
            onBack = portabilityCallbacks.onBack,
        )
        portabilityState is PortabilityWorkflowState.RestorePassword -> RestorePasswordScreen(
            validationMessage = portabilityState.validationMessage,
            actionsEnabled = portabilityState.actionsEnabled,
            onSubmit = portabilityCallbacks.onRestorePassword,
            onCancel = portabilityCallbacks.onCancelRestore,
            onBack = portabilityCallbacks.onBack,
        )
        portabilityState is PortabilityWorkflowState.RestorePreview -> RestorePreviewScreen(
            preview = portabilityState.preview,
            duplicateChoice = portabilityState.duplicateChoice,
            onDuplicateChoiceChange = portabilityCallbacks.onRestoreDuplicateChoice,
            onRestore = portabilityCallbacks.onRestore,
            onCancel = portabilityCallbacks.onCancelRestore,
            onBack = portabilityCallbacks.onBack,
        )
        portabilityState is PortabilityWorkflowState.NewPhone -> MoveToNewPhoneScreen(
            actionsEnabled = portabilityState.actionsEnabled,
            hasLibraryDocuments = libraryHasDocuments,
            onCreateBackup = portabilityCallbacks.onOpenBackupRestore,
            onRestoreBackup = portabilityCallbacks.onSelectRestoreBackup,
            onBack = portabilityCallbacks.onBack,
        )
        portabilityState is PortabilityWorkflowState.Operation -> PortabilityOperationScreen(
            state = portabilityState,
            onBack = portabilityCallbacks.onBack,
            onPrimaryAction = portabilityCallbacks.onOperationPrimaryAction,
        )
        showAppLockSettings && appLockState != null -> AppLockSettingsScreen(
            state = appLockState,
            authenticationAvailability = appLockAuthenticationAvailability,
            onBack = { showAppLockSettings = false },
            onSetup = onSetupAppLock,
            onTimeoutChange = onAppLockTimeoutChange,
            onDisable = onDisableAppLock,
            onLockNow = {
                showAppLockSettings = false
                onLockAppNow()
            },
            onOpenDeviceSecuritySettings = onOpenDeviceSecuritySettings,
        )
        showOcrLanguageSettings -> OcrLanguageSettingsScreen(
            selection = ocrDefaultSelection,
            recommendation = ocrRecommendation,
            modelStates = ocrModelStates,
            onSelectionChanged = onOcrDefaultSelectionChanged,
            onInstall = onOcrInstallRequested,
            onRefresh = onOcrModelRefreshRequested,
            onBack = { showOcrLanguageSettings = false },
        )
        ocrReviewState.active -> OcrReviewScreen(
            state = ocrReviewState,
            onBack = onCloseOcrReview,
            onBeginEdit = onOcrReviewBeginEdit,
            onDraftChange = onOcrReviewDraftChange,
            onSaveCorrection = onOcrReviewSave,
            onCancelEdit = onOcrReviewCancelEdit,
            onRevertCorrection = onOcrReviewRevert,
            onSelectPage = onOcrReviewPageSelected,
            onRerunPage = {
                if (onOcrReviewRerunPage != null) {
                    ocrOperationPrompt = OcrOperationPrompt.RERUN_PAGE
                }
            },
            onRerunDocument = {
                if (onOcrReviewRerunDocument != null) {
                    ocrOperationPrompt = OcrOperationPrompt.RERUN_DOCUMENT
                }
            },
            onCancelRerun = onOcrReviewCancelRerun,
        )
        shareSafeWorkflowState != ShareSafeCopyWorkflowState.Hidden &&
            shareSafeWorkflowState != ShareSafeCopyWorkflowState.CardCopyHandoff ->
            ShareSafeCopyScreen(
                state = shareSafeWorkflowState,
                searchWorkflow = searchWorkflow,
                onBack = onShareSafeBack,
                onRecipe = onShareSafeRecipe,
                onPage = onShareSafePage,
                onAddRedaction = onShareSafeAddRedaction,
                onSelectRedaction = onShareSafeSelectRedaction,
                onUpdateRedaction = onShareSafeUpdateRedaction,
                onDeleteRedaction = onShareSafeDeleteRedaction,
                onWatermarkEnabled = onShareSafeWatermarkEnabled,
                onPurpose = onShareSafePurpose,
                onDateEnabled = onShareSafeDateEnabled,
                onDate = onShareSafeDate,
                onPlacement = onShareSafePlacement,
                onOpacity = onShareSafeOpacity,
                onTargetEnabled = onShareSafeTargetEnabled,
                onTargetBytes = onShareSafeTargetBytes,
                onNext = onShareSafeNext,
                onPrepare = onShareSafePrepare,
                onSave = onShareSafeSave,
                onShare = onShareSafeShare,
                onRetry = onShareSafeRetry,
            )
        targetSizeWorkflowState != TargetSizeWorkflowState.Hidden -> FitUploadLimitScreen(
            state = targetSizeWorkflowState,
            onBack = onFitLimitClose,
            onPresetSelected = onFitLimitPresetSelected,
            onCustomSelected = onFitLimitCustomSelected,
            onCustomTextChanged = onFitLimitCustomTextChanged,
            onCustomUnitChanged = onFitLimitCustomUnitChanged,
            onPrepare = onFitLimitPrepare,
            onCancel = onFitLimitCancel,
            onUseAlternative = onFitLimitUseAlternative,
            onChangeLimit = onFitLimitChange,
            onSave = onFitLimitSave,
            onShare = onFitLimitShare,
            onRetry = onFitLimitRetry,
        )
        cardCopyWorkflowState != CardCopyWorkflowState.Hidden -> CardCopyScreen(
            state = cardCopyWorkflowState,
            onBack = onCardCopyBack,
            onScan = onCardCopyScan,
            onCameraCapture = onCardCopyCapture,
            onCancelCamera = onCancelCardCamera,
            onImport = onCardCopyImport,
            onContinueReview = onCardCopyContinueReview,
            onRotate = onCardCopyRotate,
            onRemove = onCardCopyRemove,
            onSwap = onCardCopySwap,
            onContinueLayout = onCardCopyContinueLayout,
            onPageSize = onCardCopyPageSize,
            onLayout = onCardCopyLayout,
            onSpacing = onCardCopySpacing,
            onAlignment = onCardCopyAlignment,
            onShowPreview = onCardCopyShowPreview,
            onPrepare = onCardCopyPrepare,
            onSave = onCardCopySave,
            onShare = onCardCopyShare,
            onRetry = onCardCopyRetry,
            onOpenRedaction = onCardCopyOpenRedaction,
            onAddRedaction = onCardCopyAddRedaction,
            onSelectRedaction = onCardCopySelectRedaction,
            onUpdateRedaction = onCardCopyUpdateRedaction,
            onDeleteRedaction = onCardCopyDeleteRedaction,
            onUndoRedaction = onCardCopyUndoRedaction,
            onRedoRedaction = onCardCopyRedoRedaction,
            onApplyRedactions = onCardCopyApplyRedactions,
            onContinueShareSafe = onCardCopyContinueShareSafe,
        )
        currentScreen == PageHarborScreen.OcrResult && ocrUiState is OcrUiState.Success -> {
            OcrResultScreen(
                onSearchRedact = onSearchRedact,
                result = ocrUiState.result,
                pageUris = scannedPageUris,
                pageMetadata = documentPages.map(DocumentPage::imageMetadata),
                pageRotations = documentPages.map(DocumentPage::rotation),
                selectedPageIndex = ocrSelectedPageIndex,
                onSelectedPageChange = onOcrSelectedPageChange,
                snackbarHostState = snackbarHostState,
                onBack = { navigateTo(PageHarborScreen.ScanResult) },
                onRecognizeAgain = {
                    if (onRecognizeTextWithLanguage != null) {
                        ocrOperationPrompt = OcrOperationPrompt.RECOGNIZE_TEXT
                    } else {
                        navigateTo(PageHarborScreen.ScanResult)
                        onRecognizeText()
                    }
                },
                onChangeScript = if (onRecognizeTextWithLanguage != null) {
                    { ocrOperationPrompt = OcrOperationPrompt.RECOGNIZE_TEXT }
                } else null,
                onClearRecognizedText = {
                    navigateTo(PageHarborScreen.ScanResult)
                    onClearRecognizedText()
                },
                onSaveSearchablePdf = {
                    navigateTo(PageHarborScreen.ScanResult)
                    if (onSaveSearchablePdfWithLanguage != null) {
                        ocrOperationPrompt = OcrOperationPrompt.SEARCHABLE_PDF
                    } else {
                        onSaveSearchablePdf()
                    }
                },
                onCopyText = { text ->
                    val copied = if (onCopyRecognizedText != null) {
                        onCopyRecognizedText(text)
                        true
                    } else {
                        copyPlainTextToClipboard(
                            context = context,
                            label = context.getString(R.string.ocr_result_heading),
                            text = text,
                        )
                    }
                    if (copied) {
                        coroutineScope.launch { showTransientFeedback(copiedMessage) }
                    }
                },
            )
        }
        currentScreen == PageHarborScreen.ScanResult &&
            scannerSpikeState is ScannerSpikeState.ResultSummary -> ScanResultScreen(
            result = scannerSpikeState,
            snackbarHostState = snackbarHostState,
            pdfSaveState = pdfSaveState,
            pdfShareState = pdfShareState,
            pageExportState = pageExportState,
            ocrUiState = ocrUiState,
            searchablePdfSaveState = searchablePdfSaveState,
            documentPages = documentPages,
            libraryDocument = libraryDocument,
            selectedPageId = selectedPageId,
            onSelectPage = { selectedPageId = it },
            openedPagePersistentId = openedPagePersistentId,
            pageToolsRequestId = pageToolsRequestId,
            libraryFolders = libraryUiState.folders,
            libraryActionState = libraryUiState.actionState,
            smartNameState = libraryDocument?.documentId?.let(libraryUiState.smartNameStates::get),
            importUiState = importUiState,
            onPageFilterChange = onPageFilterChange,
            onPageAdjustmentsChange = onPageAdjustmentsChange,
            batchEditor = batchEditor,
            documentRevision = documentRevision,
            documentOwnerToken = documentOwnerToken,
            onReviewedShadowGlare = onReviewedShadowGlare,
            onReviewedWhitening = onReviewedWhitening,
            onReviewedBleedThrough = onReviewedBleedThrough,
            onReviewedCreaseStain = onReviewedCreaseStain,
            onReviewedMoire = onReviewedMoire,
            onBookSplit = onBookSplit,
            onCurvature = onCurvature,
            onImportCrop = onImportCrop,
            onObjectRemoval = onObjectRemoval,
            onFingerRemoval = onFingerRemoval,
            onCollage = onCollage,
            annotationEditor = annotationEditor,
            onOpenAnnotations = onOpenAnnotations,
            onAnnotationsApply = onAnnotationsApply,
            historyState = historyState,
            onDocumentUndo = onDocumentUndo,
            onDocumentRedo = onDocumentRedo,
            onPageRotate = onPageRotate,
            onPageMove = onPageMove,
            onPageRemove = onPageRemove,
            onSaveToLibrary = onSaveToLibrary,
            onExtractLibraryPages = onExtractLibraryPages,
            onRenameLibraryDocument = onRenameLibraryDocument,
            onRequestSmartName = onRequestSmartName,
            onMoveLibraryDocument = onMoveLibraryDocument,
            onDeleteLibraryDocument = onDeleteLibraryDocument,
            onConsumeLibraryAction = onConsumeLibraryAction,
            onBack = { navigateTo(PageHarborScreen.Home) },
            onOpenPptx = onOpenPptx,
            onOpenIntegrity = onOpenIntegrity,
            onOpenPhoto = onOpenPhoto,
            onOpenAssistance = onOpenAssistance,
            onOpenTranslation = onOpenTranslation,
            onOpenDocx = onOpenDocx,
            onOpenWorkflows = onOpenWorkflows,
            onSavePdf = onSavePdf,
            onExportWithQuality = onExportWithQuality,
            onSaveSearchablePdf = {
                if (onSaveSearchablePdfWithLanguage != null) {
                    ocrOperationPrompt = OcrOperationPrompt.SEARCHABLE_PDF
                } else {
                    onSaveSearchablePdf()
                }
            },
            onSharePdf = onSharePdf,
            onShareWithSync = onShareWithSync,
            onPasswordPdfExport = onPasswordPdfExport,
            onLocalPdfTools = onLocalPdfTools,
            onFitUploadLimit = onOpenFitUploadLimit,
            onShareSafeCopy = onOpenShareSafeCopy,
            onSearchRedact = { onSearchRedact("") },
            onExportPages = onExportPages,
            onRecognizeText = { index ->
                onOcrSelectedPageChange(index)
                if (onRecognizeTextWithLanguage != null) {
                    ocrOperationPrompt = OcrOperationPrompt.RECOGNIZE_TEXT
                } else {
                    onRecognizeText()
                }
            },
            onViewRecognizedText = { index ->
                onOcrSelectedPageChange(index)
                if (libraryDocument != null) onOpenOcrReview()
                else navigateTo(PageHarborScreen.OcrResult)
            },
            onManualScan = onAddCameraPages,
            onImportFiles = onAddFiles,
            onAddGooglePages = onAddGooglePages,
            onNewCamera = onManualScan,
            onNewGoogle = onScanDocument,
            cleanSavedDocument = cleanSavedDocument,
            onCancelImport = onCancelImport,
            onDiscard = { navigateTo(PageHarborScreen.Home); onClearScanResult() },
        )
        else -> LibraryHomeScreen(
            homeGrid = homeGrid,
            documentGrid = documentGrid,
            draftRecoveryEnabled = draftRecoveryEnabled,
            onToggleDraftRecovery = onToggleDraftRecovery,
            snackbarHostState = snackbarHostState,
            libraryUiState = libraryUiState,
            hasLibraryDocuments = libraryHasDocuments,
            scannerSpikeState = scannerSpikeState,
            hasActiveSession = documentPages.isNotEmpty(),
            importUiState = importUiState,
            showBuildDetails = BuildConfig.SHOW_BUILD_DETAILS,
            buildTypeLabel = BuildConfig.BUILD_TYPE_LABEL,
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            gitRevision = BuildConfig.GIT_REVISION,
            showPrivacyInfo = showPrivacyInfo,
            showAbout = showAbout,
            thumbnailUri = libraryThumbnailUri,
            onOpenQrScanner = onOpenQrScanner,
            onOpenBusinessCard = onOpenBusinessCard,
            onOpenReceipt = onOpenReceipt,
            onOpenTable = onOpenTable,
            onOpenForms = onOpenForms,
            onOpenText = onOpenText,
            onOpenWorkflows = onOpenWorkflows,
            onOpenRecycleBin = onOpenRecycleBin,
            onOpenPacket = onOpenPacket,
            onOpenOrganization = onOpenLibraryOrganization,
            onQueryChange = onLibraryQueryChange,
            onFolderSelected = onLibraryFolderSelected,
            onSortOrderChange = onLibrarySortOrderChange,
            onOpenDocument = onOpenLibraryDocument,
            onLoadMoreSearchResults = onLoadMoreLibrarySearchResults,
            onRequestSmartName = onRequestSmartName,
            onRenameDocument = onRenameLibraryDocument,
            onMoveDocument = onMoveLibraryDocument,
            onDeleteDocument = onDeleteLibraryDocument,
            onMergeDocuments = onMergeLibraryDocuments,
            onRecognizeSelectedDocuments = onOpenOcrBatch,
            onCreateFolder = onCreateLibraryFolder,
            onRenameFolder = onRenameLibraryFolder,
            onDeleteFolder = onDeleteLibraryFolder,
            onConsumeLibraryAction = onConsumeLibraryAction,
            onManualScan = onManualScan,
            onScanDocument = onScanDocument,
            onImportFiles = onImportFiles,
            onCancelImport = onCancelImport,
            onViewScanResult = { navigateTo(PageHarborScreen.ScanResult) },
            onCardCopy = onOpenCardCopy,
            onImportDocumentTool = { invocation ->
                pendingToolImport = invocation
                onImportFiles()
            },
            onInvokeDocumentTool = { invocation ->
                val ready = invocation.requireReady()
                pendingToolInvocation = ready
            },
            onPrivacyInfo = {
                showPrivacyInfo = true
            },
            onDismissPrivacyInfo = {
                showPrivacyInfo = false
            },
            onAbout = {
                showAbout = true
            },
            onDismissAbout = {
                showAbout = false
            },
            onViewSourceCode = onViewSourceCode,
            onRateRme = onRateRme,
            onSuggestFeature = onSuggestFeature,
            onShareRme = onShareRme,
            onOcrLanguage = { showOcrLanguageSettings = true },
            onAppLock = { showAppLockSettings = true },
            onMoveFromScanner = portabilityCallbacks.onOpenMigration,
            onBackupRestore = portabilityCallbacks.onOpenBackupRestore,
            onMoveToNewPhone = portabilityCallbacks.onOpenNewPhone,
            onTopLevelBack = ::handleTopLevelBack,
            onTopLevelBackSequenceReset = exitController::reset,
            onTransientUiBusyChange = { libraryTransientUiBusy = it },
            documentsDestinationRequestId = documentsDestinationRequestId,
            selectedDestination = libraryDestination,
            onDestinationSelected = { libraryDestinationIndex = it.ordinal },
        )
        }

        ocrOperationPrompt?.let { prompt ->
            OcrOperationDialog(
                defaultSelection = ocrDefaultSelection,
                recommendation = ocrRecommendation,
                modelStates = ocrModelStates,
                onInstall = onOcrInstallRequested,
                onRefresh = onOcrModelRefreshRequested,
                onDismiss = { ocrOperationPrompt = null },
                onConfirm = { selection, useAsDefault ->
                    ocrOperationPrompt = null
                    when (prompt) {
                        OcrOperationPrompt.RECOGNIZE_TEXT -> {
                            if (currentScreen == PageHarborScreen.OcrResult) navigateTo(PageHarborScreen.ScanResult)
                            onRecognizeTextWithLanguage?.invoke(selection, useAsDefault)
                        }
                        OcrOperationPrompt.SEARCHABLE_PDF ->
                            onSaveSearchablePdfWithLanguage?.invoke(selection, useAsDefault)
                        OcrOperationPrompt.RERUN_PAGE ->
                            onOcrReviewRerunPage?.invoke(selection, useAsDefault)
                        OcrOperationPrompt.RERUN_DOCUMENT ->
                            onOcrReviewRerunDocument?.invoke(selection, useAsDefault)
                        OcrOperationPrompt.BATCH ->
                            onStartOcrBatch?.invoke(selection, useAsDefault)
                    }
                },
            )
        }

        val batchSetup = ocrBatchState as? OcrBatchUiState.Setup
        if (batchSetup != null && ocrOperationPrompt != OcrOperationPrompt.BATCH) {
            OcrBatchSetupDialog(
                state = batchSetup,
                onModeChange = onOcrBatchModeChange,
                onChooseLanguage = {
                    if (onStartOcrBatch != null) ocrOperationPrompt = OcrOperationPrompt.BATCH
                },
                onDismiss = onDismissOcrBatch,
            )
        }
        OcrBatchStatusDialog(
            state = ocrBatchState,
            onCancel = onCancelOcrBatch,
            onRetryFailed = onRetryOcrBatch,
            onDone = onDismissOcrBatch,
        )

        LaunchedEffect(scannerSpikeState) {
            when (scannerSpikeState) {
                is ScannerSpikeState.ResultSummary -> {
                    if (autoNavigateToScanResult) navigateTo(PageHarborScreen.ScanResult)
                }
                ScannerSpikeState.Cancelled -> {
                    showTransientFeedback(scanCancelledMessage)
                }

                ScannerSpikeState.Error -> {
                    showTransientFeedback(scannerErrorMessage)
                }

                ScannerSpikeState.Idle,
                ScannerSpikeState.Preparing,
                -> Unit
            }
        }

        LaunchedEffect(importUiState) {
            val message = when (importUiState) {
                is DocumentImportUiState.Completed -> {
                    navigateTo(PageHarborScreen.ScanResult)
                    pendingToolImport?.let { invocation ->
                        pendingToolImport = null
                        if (documentPages.isNotEmpty() &&
                            invocation.operation.inputCardinality == ToolInputCardinality.EXACTLY_ONE
                        ) {
                            continueDocumentTool(invocation, documentId = null)
                        }
                    }
                    when {
                        importUiState.skippedItems > 0 -> context.getString(
                            R.string.import_completed_partial,
                            importUiState.importedPages,
                            importUiState.skippedItems,
                        )
                        importUiState.importedPages == 1 ->
                            context.getString(R.string.import_completed_one)
                        else -> context.getString(
                            R.string.import_completed_many,
                            importUiState.importedPages,
                        )
                    }
                }

                DocumentImportUiState.Cancelled -> {
                    pendingToolImport = null
                    importCancelledMessage
                }
                is DocumentImportUiState.Error -> {
                    pendingToolImport = null
                    when (importUiState.reason) {
                        DocumentImportError.BUSY -> importBusyMessage
                        DocumentImportError.EMPTY_INPUT -> importUnreadableMessage
                        DocumentImportError.UNSUPPORTED_TYPE -> importUnsupportedMessage
                        DocumentImportError.UNREADABLE_SOURCE -> importUnreadableMessage
                        DocumentImportError.INVALID_IMAGE -> importInvalidImageMessage
                        DocumentImportError.PDF_UNREADABLE -> importPdfUnreadableMessage
                        DocumentImportError.PAGE_LIMIT_EXCEEDED -> importLimitMessage
                        DocumentImportError.SOURCE_TOO_LARGE -> importTooLargeMessage
                        DocumentImportError.TEMPORARY_FILE_FAILED -> importTemporaryFileMessage
                        DocumentImportError.INSUFFICIENT_STORAGE -> importStorageMessage
                        DocumentImportError.INSUFFICIENT_MEMORY -> importMemoryMessage
                        DocumentImportError.INTERRUPTED -> importInterruptedMessage
                    }
                }

                DocumentImportUiState.Idle,
                DocumentImportUiState.Selecting,
                is DocumentImportUiState.Processing,
                -> null
            }
            if (message != null) showTransientFeedback(message)
        }

        LaunchedEffect(pdfSaveState) {
            val message = when (pdfSaveState) {
                is PdfSaveState.Error -> when (pdfSaveState.result) {
                    PdfExportResult.SourceMissing -> pdfSourceMissingMessage
                    PdfExportResult.SourceTooLarge -> sourceTooLargeMessage
                    PdfExportResult.DestinationUnavailable -> pdfDestinationUnavailableMessage
                    PdfExportResult.WriteFailed -> pdfWriteFailedMessage
                    PdfExportResult.Success -> null
                }

                PdfSaveState.Saved -> pdfSavedMessage
                PdfSaveState.Cancelled -> pdfCancelledMessage

                PdfSaveState.Idle,
                PdfSaveState.ChoosingDestination,
                PdfSaveState.Saving,
                -> null
            }

            if (message != null) {
                showTransientFeedback(message)
            }
        }

        LaunchedEffect(pdfShareState) {
            val message = when (pdfShareState) {
                is PdfShareState.Error -> when (pdfShareState.result) {
                    PdfShareError.NoPdfAvailable -> pdfShareNoPdfMessage
                    PdfShareError.SourceTooLarge -> sourceTooLargeMessage
                    PdfShareError.ShareTargetUnavailable -> pdfShareTargetUnavailableMessage
                    PdfShareError.InvalidUri -> pdfShareInvalidUriMessage
                    PdfShareError.UnexpectedFailure -> pdfShareFailedMessage
                }

                PdfShareState.Idle,
                PdfShareState.Preparing,
                -> null
            }

            if (message != null) {
                showTransientFeedback(message)
            }
        }

        LaunchedEffect(searchablePdfSaveState) {
            val message = when (searchablePdfSaveState) {
                is SearchablePdfSaveState.Error -> when (searchablePdfSaveState.reason) {
                    SearchablePdfSaveError.NO_PAGES -> searchablePdfNoPagesMessage
                    SearchablePdfSaveError.SOURCE_TOO_LARGE -> sourceTooLargeMessage
                    SearchablePdfSaveError.PREPARATION_FAILED -> searchablePdfPreparationFailedMessage
                    SearchablePdfSaveError.DESTINATION_UNAVAILABLE -> searchablePdfDestinationUnavailableMessage
                    SearchablePdfSaveError.WRITE_FAILED -> searchablePdfWriteFailedMessage
                }

                SearchablePdfSaveState.Saved -> searchablePdfSavedMessage
                SearchablePdfSaveState.Cancelled -> searchablePdfCancelledMessage

                SearchablePdfSaveState.Idle,
                SearchablePdfSaveState.Preparing,
                SearchablePdfSaveState.Recognizing,
                SearchablePdfSaveState.Generating,
                SearchablePdfSaveState.ChoosingDestination,
                SearchablePdfSaveState.Saving,
                -> null
            }

            if (message != null) {
                showTransientFeedback(message)
            }
        }

        LaunchedEffect(pageExportState) {
            val message = when (pageExportState) {
                is PageExportState.Error -> when (pageExportState.result) {
                    PageExportResult.SourceMissing -> pageExportSourceMissingMessage
                    PageExportResult.SourceTooLarge -> pageExportFailedMessage
                    PageExportResult.DestinationUnavailable ->
                        pageExportDestinationUnavailableMessage
                    PageExportResult.WriteFailed -> pageExportFailedMessage
                    PageExportResult.Success -> null
                }

                is PageExportState.Completed -> pageExportCompletedMessage
                is PageExportState.Cancelled -> pageExportCancelledMessage

                PageExportState.Idle,
                is PageExportState.ChoosingDestination,
                is PageExportState.Exporting,
                -> null
            }

            if (message != null) {
                showTransientFeedback(message)
            }
        }

        LaunchedEffect(ocrUiState) {
            val message = when (ocrUiState) {
                is OcrUiState.Error -> when (ocrUiState.reason) {
                    org.synapseworks.pageharbor.ocr.OcrUiError.NO_PAGES -> ocrNoPagesMessage
                    org.synapseworks.pageharbor.ocr.OcrUiError.ALL_PAGES_FAILED -> {
                        ocrAllPagesFailedMessage
                    }

                    org.synapseworks.pageharbor.ocr.OcrUiError.UNEXPECTED_FAILURE -> {
                        ocrUnexpectedErrorMessage
                    }
                }

                OcrUiState.Idle,
                OcrUiState.Recognizing,
                is OcrUiState.Success,
                -> null
            }

            if (message != null) {
                showTransientFeedback(message)
            }
        }
    }
}

private enum class OcrOperationPrompt {
    RECOGNIZE_TEXT,
    SEARCHABLE_PDF,
    RERUN_PAGE,
    RERUN_DOCUMENT,
    BATCH,
}

private const val TOOL_DOCUMENT_OPEN_TIMEOUT_MILLIS = 15_000L
