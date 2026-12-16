package org.synapseworks.pageharbor.library

import org.synapseworks.pageharbor.library.smartnaming.SmartNameSuggestion

import java.text.Normalizer
import java.util.Locale

enum class LibraryOcrStatus {
    NOT_INDEXED,
    PARTIAL,
    INDEXED,
    FAILED,
}

enum class LibraryDocumentState {
    ACTIVE,
    PENDING,
    TRASHED,
}

enum class LibrarySortOrder {
    MODIFIED_DESC,
    CREATED_DESC,
    DOCUMENT_DATE_DESC,
    TITLE_ASC,
}

enum class LibraryTextSourceKind {
    LOCAL_OCR,
    PDF_EMBEDDED_TEXT,
}

enum class LibraryDocumentDateProvenance {
    EXPORT_METADATA,
    USER_CONFIRMED,
    FILE_METADATA,
}

enum class LibraryDocumentDateConfidence {
    EXACT,
    AMBIGUOUS,
}

enum class LibraryFileTimeProvenance {
    EXPORT_METADATA,
    FILE_METADATA,
}

enum class LibrarySourceProvenanceKind {
    RME_SCAN,
    GENERIC_PDF,
    GENERIC_IMAGE,
    STANDARD_ZIP,
    CAMSCANNER_EXPORT,
    MICROSOFT_LENS_EXPORT,
    ADOBE_SCAN_EXPORT,
    GENIUS_SCAN_EXPORT,
    RME_BACKUP,
    OTHER,
}

enum class LibrarySearchMatch {
    TITLE,
    FOLDER,
    OCR,
    TAG,
}

enum class LibraryOcrArtifactVerification {
    CURRENT_VERIFIED,
    LEGACY_UNVERIFIED,
}

enum class LibraryOcrCorrectionAlignment {
    LINE_ALIGNED,
    FREEFORM,
}

enum class LibraryOcrCommitResult {
    APPLIED,
    STALE,
    NOT_FOUND,
}

enum class OcrBatchJobState {
    READY,
    PROCESSING,
    INTERRUPTED,
    CANCELLED,
    COMPLETED,
    FAILED,
}

enum class OcrBatchItemState {
    PENDING,
    RETRY_PENDING,
    WAITING_FOR_MODEL,
    PROCESSING,
    COMPLETED,
    FAILED,
    SKIPPED,
}

enum class OcrBatchCompletionResult {
    APPLIED,
    STALE_INPUT,
    STALE_CLAIM,
    NOT_FOUND,
}

data class LibraryFolder(
    val id: String,
    val name: String,
    val documentCount: Int = 0,
    val parentFolderId: String? = null,
)

data class LibraryDocumentSummary(
    val id: String,
    val title: String,
    val createdAtMillis: Long,
    val modifiedAtMillis: Long,
    val documentDateEpochDay: Long? = null,
    val documentDateProvenance: LibraryDocumentDateProvenance? = null,
    val importedAtMillis: Long? = null,
    val pageCount: Int,
    val folderId: String?,
    val folderName: String?,
    val thumbnailRelativePath: String?,
    val ocrStatus: LibraryOcrStatus,
    val searchMatch: LibrarySearchMatch? = null,
    val searchSnippet: String? = null,
    val matchingPageId: String? = null,
    val matchingPagePosition: Int? = null,
    val isFavorite: Boolean = false,
)

data class LibraryPageRecord(
    val id: String,
    val position: Int,
    val relativePath: String,
    val contentType: String,
    val sourceCategory: String,
    val width: Int?,
    val height: Int?,
    val sourceByteCount: Long?,
    val rotationDegrees: Int,
    val filterName: String,
    val ocrText: String?,
    val ocrError: String?,
    val contentSha256: String? = null,
    val visualRevision: Long = 0,
    val ocrStateRevision: Long = 0,
    val activeOcrArtifactRevision: Long? = null,
)

data class LibraryDocumentRecord(
    val summary: LibraryDocumentSummary,
    val pages: List<LibraryPageRecord>,
)

data class LibraryOcrPageSnapshot(
    val documentId: String,
    val pageId: String,
    val pagePosition: Int,
    val documentContentRevision: Long,
    val pageVisualRevision: Long,
    val ocrStateRevision: Long,
    val activeArtifactRevision: Long?,
    val contentSha256: String?,
    val rotationDegrees: Int,
    val filterName: String,
)

data class LibraryOcrArtifactDraft(
    val inputFingerprintVersion: Int,
    val inputFingerprint: String,
    val contentSha256: String,
    val rotationDegrees: Int,
    val filterName: String,
    val uprightWidth: Int,
    val uprightHeight: Int,
    val coordinateSystemVersion: Int,
    val transformVersion: Int,
    val actualScript: String?,
    val recognizerId: String,
    val pipelineVersion: String,
    val clientVersion: String?,
    val delivery: String,
    val recognizedAtMillis: Long,
    val rawText: String,
    val lines: List<LibraryOcrLineDraft> = emptyList(),
    val textSourceKind: LibraryTextSourceKind = LibraryTextSourceKind.LOCAL_OCR,
    val sourceDescriptor: String? = null,
) {
    init {
        require(inputFingerprintVersion > 0)
        require(inputFingerprint.isNotBlank())
        require(contentSha256.isNotBlank())
        require(rotationDegrees in setOf(0, 90, 180, 270))
        require(filterName.isNotBlank())
        require(uprightWidth > 0 && uprightHeight > 0)
        require(coordinateSystemVersion > 0 && transformVersion > 0)
        require(actualScript == null || actualScript.isSupportedOcrScriptId())
        require(textSourceKind != LibraryTextSourceKind.LOCAL_OCR || actualScript != null)
        require(sourceDescriptor == null || sourceDescriptor.length in 1..512)
        require(recognizerId.isNotBlank())
        require(pipelineVersion.isNotBlank())
        require(delivery.isNotBlank())
        require(recognizedAtMillis >= 0L)
        require(lines.map(LibraryOcrLineDraft::lineOrdinal) == lines.indices.toList())
        require(lines.size <= MAX_OCR_LINES_PER_PAGE)
    }
}

data class LibraryOcrLineDraft(
    val lineOrdinal: Int,
    val rawText: String,
    val topLeftX: Double,
    val topLeftY: Double,
    val topRightX: Double,
    val topRightY: Double,
    val bottomRightX: Double,
    val bottomRightY: Double,
    val bottomLeftX: Double,
    val bottomLeftY: Double,
    val baselineStartX: Double,
    val baselineStartY: Double,
    val baselineEndX: Double,
    val baselineEndY: Double,
    val baselineAngleDegrees: Double,
    val writingOrientation: String? = null,
) {
    init {
        require(lineOrdinal >= 0)
        val coordinates = listOf(
            topLeftX,
            topLeftY,
            topRightX,
            topRightY,
            bottomRightX,
            bottomRightY,
            bottomLeftX,
            bottomLeftY,
            baselineStartX,
            baselineStartY,
            baselineEndX,
            baselineEndY,
        )
        require(coordinates.all { it.isFinite() && it in 0.0..1.0 })
        require(baselineAngleDegrees.isFinite())
    }
}

data class LibraryOcrCorrectionDraft(
    val correctedText: String,
    val alignment: LibraryOcrCorrectionAlignment,
    val correctedLines: List<String> = emptyList(),
) {
    init {
        if (alignment == LibraryOcrCorrectionAlignment.FREEFORM) {
            require(correctedLines.isEmpty())
        }
    }
}

data class LibraryOcrPageOutcomeDraft(
    val expected: LibraryOcrPageSnapshot,
    val artifact: LibraryOcrArtifactDraft? = null,
    val safeErrorCode: String? = null,
) {
    init {
        require((artifact == null) != (safeErrorCode == null))
        require(safeErrorCode == null || safeErrorCode.isSafeOcrErrorCode())
    }
}

data class LibraryEffectiveOcrPage(
    val documentId: String,
    val pageId: String,
    val pagePosition: Int,
    val effectiveText: String,
    val rawText: String,
    val correctedText: String?,
    val alignment: LibraryOcrCorrectionAlignment?,
    val artifactRevision: Long,
    val activeArtifactRevision: Long,
    val correctionBaseArtifactRevision: Long?,
    val documentContentRevision: Long,
    val pageVisualRevision: Long,
    val ocrStateRevision: Long,
    val inputFingerprintVersion: Int?,
    val inputFingerprint: String?,
    val coordinateSystemVersion: Int?,
    val transformVersion: Int?,
    val uprightWidth: Int?,
    val uprightHeight: Int?,
    val verification: LibraryOcrArtifactVerification,
    val actualScript: String?,
    val recognizerId: String,
    val textSourceKind: LibraryTextSourceKind = LibraryTextSourceKind.LOCAL_OCR,
    val sourceDescriptor: String? = null,
    val lines: List<LibraryEffectiveOcrLine>,
    /** Verified source geometry retained for conservative freeform PDF reconciliation. */
    val sourceGeometryLines: List<LibraryEffectiveOcrLine> = lines,
)

data class LibraryEffectiveOcrLine(
    val lineOrdinal: Int,
    val text: String,
    val topLeftX: Double,
    val topLeftY: Double,
    val topRightX: Double,
    val topRightY: Double,
    val bottomRightX: Double,
    val bottomRightY: Double,
    val bottomLeftX: Double,
    val bottomLeftY: Double,
    val baselineStartX: Double,
    val baselineStartY: Double,
    val baselineEndX: Double,
    val baselineEndY: Double,
    val baselineAngleDegrees: Double,
    val writingOrientation: String?,
)

/**
 * One bounded page snapshot for the OCR review UI.
 *
 * [rawText] and [actualScript] always describe the latest active recognition artifact. A
 * correction can remain pinned to an older artifact after re-recognition, so review must not use
 * [LibraryEffectiveOcrPage.rawText] as a synonym for the latest raw result.
 */
data class LibraryOcrReviewPage(
    val snapshot: LibraryOcrPageSnapshot,
    val rawText: String?,
    val effectiveText: String?,
    val correctedText: String?,
    val actualScript: String?,
    val recognizedAtMillis: Long?,
    val correctionBaseArtifactRevision: Long?,
    val rawLines: List<String>,
) {
    val hasCorrection: Boolean
        get() = correctedText != null
}

data class LibrarySearchHit(
    val documentId: String,
    val documentTitle: String,
    val pageId: String?,
    val currentPagePosition: Int?,
    val matchType: LibrarySearchMatch,
    val snippet: String?,
)

sealed interface LibrarySearchState {
    data object Idle : LibrarySearchState

    data class TooShort(val query: String) : LibrarySearchState

    data class Loading(val query: String) : LibrarySearchState

    data class Results(
        val query: String,
        val hits: List<LibrarySearchHit>,
        val canLoadMore: Boolean,
        val hasMoreResults: Boolean = canLoadMore,
    ) : LibrarySearchState
}

sealed interface SmartNameUiState {
    data object Loading : SmartNameUiState
    data class Available(val suggestion: SmartNameSuggestion) : SmartNameUiState
    data object Unavailable : SmartNameUiState
}

data class OcrBatchTarget(
    val itemId: String,
    val documentId: String,
    val pageId: String,
    val ordinal: Int,
    val requestedScriptSelection: String,
    val resolvedScript: String,
    val expectedInputFingerprintVersion: Int? = null,
    val expectedInputFingerprint: String? = null,
) {
    init {
        require(requestedScriptSelection.isSupportedOcrSelectionId())
        require(resolvedScript.isSupportedOcrScriptId())
    }
}

data class OcrBatchClaim(
    val jobId: String,
    val itemId: String,
    val documentId: String,
    val pageId: String,
    val runGeneration: Long,
    val claimToken: String,
    val requestedScriptSelection: String,
    val resolvedScript: String,
    val expected: LibraryOcrPageSnapshot,
    val expectedInputFingerprintVersion: Int?,
    val expectedInputFingerprint: String?,
)

data class OcrBatchProgressSnapshot(
    val documentTotal: Int,
    val completedDocuments: Int,
    val retryableItems: Int,
)

data class LibraryOcrRestorePageState(
    val backupPageId: String,
    val ocrStateRevision: Long,
    val activeArtifactRevision: Long?,
    val ocrError: String?,
    val artifacts: List<LibraryPageOcrArtifactEntity>,
    val lines: List<LibraryPageOcrLineEntity>,
    val correction: LibraryPageOcrCorrectionEntity?,
    val correctionLines: List<LibraryPageOcrCorrectionLineEntity>,
)

sealed interface LibraryResult<out T> {
    data class Success<T>(val value: T, val warning: LibraryWarning? = null) : LibraryResult<T>
    data class Failure(val reason: LibraryError) : LibraryResult<Nothing>
}

enum class LibraryWarning {
    THUMBNAIL_UNAVAILABLE,
    /** Removed from Room and the live library; quarantined private bytes await cleanup retry. */
    DELETION_CLEANUP_PENDING,
}

enum class LibraryError {
    EMPTY_DOCUMENT,
    PAGE_LIMIT_EXCEEDED,
    INVALID_SELECTION,
    TITLE_REQUIRED,
    DUPLICATE_FOLDER,
    DOCUMENT_NOT_FOUND,
    FOLDER_NOT_FOUND,
    SOURCE_MISSING,
    SOURCE_TOO_LARGE,
    STORAGE_UNAVAILABLE,
    DATABASE_UNAVAILABLE,
    DELETION_RECOVERY_PENDING,
    DELETION_STATE_UNCERTAIN,
    CORRUPTED_RECORD,
    SAVE_REQUIRED,
    OPERATION_INTERRUPTED,
}

internal fun normalizeLibraryTitle(value: String): String =
    value.trim().replace(Regex("\\s+"), " ").take(MAX_LIBRARY_TITLE_LENGTH)

internal fun normalizeFolderName(value: String): String =
    value.trim().replace(Regex("\\s+"), " ").take(MAX_FOLDER_NAME_LENGTH)

internal fun String.toFtsPrefixQuery(): String? {
    val normalized = normalizeSearchText(this)
    val tokens = SEARCH_TOKEN_REGEX.findAll(normalized)
        .flatMap { match -> searchTermsForToken(match.value).asSequence() }
        .filter(String::isNotBlank)
        .take(MAX_SEARCH_TOKENS)
        .toList()
    if (tokens.isEmpty()) return null
    // Tokens contain only letters and numbers. Whitespace is FTS4's portable implicit-AND
    // syntax; the explicit AND operator is not enabled by every Android SQLite build.
    return tokens.joinToString(" ") { token -> "$token*" }
}

internal fun String.isUsefulLibrarySearchQuery(): Boolean {
    val tokens = SEARCH_TOKEN_REGEX.findAll(normalizeSearchText(this)).map { it.value }.toList()
    if (tokens.isEmpty()) return false
    return tokens.any { token ->
        token.codePoints().anyMatch(::isCjkSearchCodePoint) || token.codePointCount(0, token.length) >= 2
    }
}

internal fun matchesLibrarySearchText(value: String, query: String): Boolean {
    val normalizedValue = normalizeSearchText(value)
    val valueTokens = SEARCH_TOKEN_REGEX.findAll(normalizedValue).map { it.value }.toList()
    val queryTokens = SEARCH_TOKEN_REGEX.findAll(normalizeSearchText(query)).map { it.value }.toList()
    return queryTokens.isNotEmpty() && queryTokens.all { queryToken ->
        if (queryToken.codePoints().anyMatch(::isCjkSearchCodePoint)) {
            normalizedValue.contains(queryToken)
        } else {
            valueTokens.any { valueToken -> valueToken.startsWith(queryToken) }
        }
    }
}

internal fun searchAuxiliaryTerms(value: String): String = buildList {
    SEARCH_TOKEN_REGEX.findAll(normalizeSearchText(value)).forEach { match ->
        addAll(cjkTerms(match.value, preferBigrams = false))
    }
}.joinToString(" ")

internal fun normalizeSearchText(value: String): String =
    Normalizer.normalize(value, Normalizer.Form.NFC).lowercase(Locale.ROOT)

private fun searchTermsForToken(token: String): List<String> {
    val cjk = cjkTerms(token, preferBigrams = true)
    if (cjk.isEmpty()) return listOf(token.take(MAX_SEARCH_TOKEN_LENGTH))
    val nonCjk = buildString {
        token.codePoints().forEach { codePoint ->
            if (!isCjkSearchCodePoint(codePoint)) appendCodePoint(codePoint) else append(' ')
        }
    }.split(' ').filter(String::isNotBlank).map { it.take(MAX_SEARCH_TOKEN_LENGTH) }
    return nonCjk + cjk
}

private fun cjkTerms(value: String, preferBigrams: Boolean): List<String> {
    val result = mutableListOf<String>()
    val run = mutableListOf<Int>()
    fun flush() {
        if (run.isEmpty()) return
        if (!preferBigrams || run.size == 1) {
            run.forEach { codePoint -> result += "u1${codePoint.toString(16).padStart(6, '0')}" }
        }
        if (run.size > 1) {
            run.zipWithNext().forEach { (first, second) ->
                result += "u2${first.toString(16).padStart(6, '0')}${second.toString(16).padStart(6, '0')}"
            }
        }
        run.clear()
    }
    value.codePoints().forEach { codePoint ->
        if (isCjkSearchCodePoint(codePoint)) run += codePoint else flush()
    }
    flush()
    return result
}

// Auxiliary index tokens identify the page but SQLite cannot align them to its displayed OCR.
internal fun String.librarySnippetAnchor(): String =
    takeIf { it.isNotEmpty() && length <= 160 && codePoints().anyMatch(::isCjkSearchCodePoint) }.orEmpty()

internal fun literalLibraryEvidenceRange(text: String, query: String): IntRange? {
    if (query.isBlank()) return null
    var start = text.indexOf(query, ignoreCase = true)
    while (start >= 0) {
        val previous = if (start == 0) null else text.codePointBefore(start)
        if (previous == null || !Character.isLetterOrDigit(previous) ||
            isCjkSearchCodePoint(previous) || isCjkSearchCodePoint(query.codePointAt(0))
        ) {
            return start until start + query.length
        }
        start = text.indexOf(query, startIndex = start + 1, ignoreCase = true)
    }
    return null
}

private fun isCjkSearchCodePoint(codePoint: Int): Boolean = when (Character.UnicodeScript.of(codePoint)) {
    Character.UnicodeScript.HAN,
    Character.UnicodeScript.HIRAGANA,
    Character.UnicodeScript.KATAKANA,
    Character.UnicodeScript.HANGUL,
    -> true

    else -> false
}

const val MAX_LIBRARY_TITLE_LENGTH = 120
const val MAX_FOLDER_NAME_LENGTH = 80
private const val MAX_SEARCH_TOKEN_LENGTH = 64
private const val MAX_SEARCH_TOKENS = 8
const val MAX_OCR_LINES_PER_PAGE = 5_000
internal const val AUTOMATIC_OCR_SELECTION_ID = "AUTOMATIC"
internal val SUPPORTED_OCR_SCRIPT_IDS = setOf("LATIN", "CHINESE", "DEVANAGARI", "JAPANESE", "KOREAN")
internal fun String.isSupportedOcrScriptId(): Boolean = this in SUPPORTED_OCR_SCRIPT_IDS
internal fun String.isSupportedOcrSelectionId(): Boolean =
    this == AUTOMATIC_OCR_SELECTION_ID || isSupportedOcrScriptId()
internal fun String.isSafeOcrErrorCode(): Boolean =
    length in 1..64 && matches(Regex("[A-Z][A-Z0-9_]*"))
private val SEARCH_TOKEN_REGEX = Regex("[\\p{L}\\p{M}\\p{N}]+")
