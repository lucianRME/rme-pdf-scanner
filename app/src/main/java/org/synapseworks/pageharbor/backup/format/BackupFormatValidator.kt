package org.synapseworks.pageharbor.backup.format

import java.util.UUID

object BackupFormatValidator {
    private fun validateTags(manifest: BackupManifest) {
        if (manifest.tags.size > 256 || (manifest.formatVersion < 8 && manifest.tags.isNotEmpty())) {
            invalidMetadata("The tag catalog is invalid.")
        }
        val ids = HashSet<String>()
        val names = HashSet<String>()
        manifest.tags.forEach { tag ->
            BackupPathValidator.requireStableId(tag.tagId, "tagId")
            val name = org.synapseworks.pageharbor.library.organization.LibraryTagRules.name(tag.name)
                ?: invalidMetadata("A tag name is invalid.")
            if (name.display != tag.name || !ids.add(tag.tagId) || !names.add(name.key)) {
                invalidMetadata("The tag catalog has invalid or duplicate entries.")
            }
        }
    }

    internal fun validateDocumentOrganization(document: BackupDocumentRecord, version: Int, knownTags: Set<String>) {
        if ((version < 8 && (document.favorite || document.tagIds.isNotEmpty())) ||
            (version >= 8 && !document.organizationMetadataPresent) ||
            document.tagIds.size > 32 || document.tagIds.toSet().size != document.tagIds.size
        ) invalidMetadata("The document organization metadata is invalid.")
        document.tagIds.forEach { id ->
            BackupPathValidator.requireStableId(id, "tagId")
            if (id !in knownTags) relationshipInvalid("A document tag relationship is invalid.")
        }
    }

    internal fun validatePaperwork(document: BackupDocumentRecord, manifest: BackupManifest, partner: (String) -> BackupDocumentRecord?) {
        val ids = document.relatedIds
        if (ids.isEmpty()) return
        if (PAPERWORK_LINKS_FEATURE !in manifest.requiredFeatures || ids.size > 32 || ids.distinct().size != ids.size)
            invalidMetadata("Invalid paperwork links.")
        for (id in ids) {
            BackupPathValidator.requireStableId(id, "relatedId")
            if (id == document.documentId || document.documentId !in partner(id)?.relatedIds.orEmpty())
                relationshipInvalid("Invalid paperwork link endpoints.")
        }
    }

    private val sha256 = Regex("[0-9a-f]{64}")
    private val featureName = Regex("[a-z0-9][a-z0-9._-]{0,127}")
    private val supportedFilters = setOf(
        "ORIGINAL",
        "AUTO_ENHANCE",
        "GRAYSCALE",
        "BLACK_AND_WHITE",
        "HIGH_CONTRAST",
        "DOCUMENT_CLEANUP",
        "SHADOW_GLARE_LOW_V1", "SHADOW_GLARE_BALANCED_V1", "SHADOW_GLARE_STRONG_V1", "PAPER_WHITE_NEUTRAL_LOW_V1", "PAPER_WHITE_NEUTRAL_BALANCED_V1", "PAPER_WHITE_NEUTRAL_STRONG_V1", "PAPER_WHITE_COLOUR_LOW_V1", "PAPER_WHITE_COLOUR_BALANCED_V1", "PAPER_WHITE_COLOUR_STRONG_V1", "BLEED_THROUGH_LOW_V1", "BLEED_THROUGH_BALANCED_V1", "BLEED_THROUGH_STRONG_V1", "CREASE_STAIN_LOW_V1", "CREASE_STAIN_BALANCED_V1", "CREASE_STAIN_STRONG_V1", "MOIRE_LOW_V1", "MOIRE_BALANCED_V1", "MOIRE_STRONG_V1",
    )

    fun validateAnnotations(page:BackupPageRecord,version:Int,limits:BackupFormatLimits) {
        try {
            require(version>=RME_BACKUP_FORMAT_VERSION_V7||page.paperSize.isEmpty())
            org.synapseworks.pageharbor.document.session.DocumentPaperSize.decode(page.paperSize)?.let{require(it.matchesPixels(page.width,page.height))}
            require(version>=RME_BACKUP_FORMAT_VERSION_V5 || page.annotations.isEmpty())
            val layer=org.synapseworks.pageharbor.document.annotation.AnnotationLayer.decode(page.annotations,if(version>=RME_BACKUP_FORMAT_VERSION_V6)2 else 1)
            require(version>=RME_BACKUP_FORMAT_VERSION_V6||layer.marks.none{it.signature!=null})
            require(BackupJsonCodec.encodePage(page).toByteArray(Charsets.UTF_8).size<=limits.maximumJsonLineBytes)
        } catch(_:IllegalArgumentException) { invalidMetadata("Invalid or incompatible annotation layer.") }
    }

    fun validateCompatibility(
        manifest: BackupManifest,
        supportedRequiredFeatures: Set<String> = emptySet(),
        limits: BackupFormatLimits = BackupFormatLimits(),
    ) {
        if (manifest.formatVersion !in setOf(
                RME_BACKUP_FORMAT_VERSION_V1,
                RME_BACKUP_FORMAT_VERSION_V2,
                RME_BACKUP_FORMAT_VERSION_V3, RME_BACKUP_FORMAT_VERSION_V4, RME_BACKUP_FORMAT_VERSION_V5, RME_BACKUP_FORMAT_VERSION_V6, RME_BACKUP_FORMAT_VERSION_V7, RME_BACKUP_FORMAT_VERSION_V8,
            ) ||
            manifest.minimumReaderVersion !in 1..RME_BACKUP_READER_VERSION ||
            manifest.minimumReaderVersion != manifest.formatVersion
        ) {
            throw backupFailure(
                BackupFormatFailure.UNSUPPORTED_VERSION,
                "The backup format requires an unsupported reader version.",
            )
        }
        if (
            manifest.requiredFeatures.distinct().size != manifest.requiredFeatures.size ||
            manifest.requiredFeatures.any { !featureName.matches(it) }
        ) {
            throw backupFailure(
                BackupFormatFailure.INVALID_METADATA,
                "The required-feature list is invalid.",
            )
        }
        if (manifest.requiredFeatures.any { it !in supportedRequiredFeatures && (it != PAPERWORK_LINKS_FEATURE || manifest.formatVersion < 8) }) {
            throw backupFailure(
                BackupFormatFailure.UNSUPPORTED_REQUIRED_FEATURE,
                "The backup requires an unsupported feature.",
            )
        }
        validateTags(manifest)
        requireCanonicalUuid(manifest.backupId)
        requireNonNegative(manifest.createdAtEpochMillis, "The backup timestamp is invalid.")
        requireBoundedText(manifest.producer.applicationId, 255, "The producer application ID is invalid.")
        requireBoundedText(manifest.producer.versionName, 128, "The producer version is invalid.")
        if (manifest.producer.versionCode <= 0) invalidMetadata("The producer version code is invalid.")
        if (
            manifest.metadata.folders != RME_BACKUP_FOLDERS_PATH ||
            manifest.metadata.documents != RME_BACKUP_DOCUMENTS_PATH ||
            manifest.metadata.pages != RME_BACKUP_PAGES_PATH ||
            manifest.metadata.sourceAssets != RME_BACKUP_SOURCE_ASSETS_PATH ||
            manifest.integrity.algorithm != "SHA-256" ||
            manifest.integrity.checksumsEntry != RME_BACKUP_CHECKSUMS_PATH
        ) {
            invalidMetadata("The manifest declares unsupported metadata or integrity paths.")
        }
        when (manifest.formatVersion) {
            RME_BACKUP_FORMAT_VERSION_V1 -> if (manifest.ocr != null) {
                invalidMetadata("A v1 manifest cannot declare v2 OCR metadata.")
            }

            RME_BACKUP_FORMAT_VERSION_V2,
            RME_BACKUP_FORMAT_VERSION_V3, RME_BACKUP_FORMAT_VERSION_V4, RME_BACKUP_FORMAT_VERSION_V5, RME_BACKUP_FORMAT_VERSION_V6, RME_BACKUP_FORMAT_VERSION_V7, RME_BACKUP_FORMAT_VERSION_V8,
            -> {
                val ocr = manifest.ocr
                    ?: invalidMetadata("A v2 manifest must declare OCR metadata.")
                validateOcrManifestShape(ocr, limits)
            }
        }
        val summary = manifest.summary
        if (
            summary.folderCount !in 0..limits.maximumFolderCount ||
            summary.documentCount !in 0..limits.maximumDocumentCount ||
            summary.pageCount !in 0..limits.maximumPageCount ||
            summary.sourceAssetCount !in 0..limits.maximumSourceAssetCount ||
            summary.contentByteLength !in 0..limits.maximumTotalUncompressedBytes
        ) {
            limitExceeded("The manifest summary exceeds configured limits.")
        }
    }

    private fun validateOcrManifestShape(ocr: BackupOcrManifest, limits: BackupFormatLimits) {
        if (ocr.documentStatesPath != RME_BACKUP_OCR_DOCUMENT_STATES_PATH ||
            ocr.pageStatesPath != RME_BACKUP_OCR_PAGE_STATES_PATH ||
            ocr.artifactsPath != RME_BACKUP_OCR_ARTIFACTS_PATH ||
            ocr.correctionsPath != RME_BACKUP_OCR_CORRECTIONS_PATH
        ) {
            invalidMetadata("The v2 manifest declares unsupported OCR metadata paths.")
        }
        if (ocr.documentStateCount !in 0..limits.maximumDocumentCount ||
            ocr.pageStateCount !in 0..limits.maximumPageCount ||
            ocr.artifactCount !in 0..limits.maximumOcrArtifactCount ||
            ocr.correctionCount !in 0..limits.maximumOcrCorrectionCount ||
            ocr.lineCount !in 0..limits.maximumOcrLineCount ||
            ocr.lineByteLength !in 0..limits.maximumTotalUncompressedBytes
        ) {
            limitExceeded("The v2 OCR summary exceeds configured limits.")
        }
        var aggregateRecords = 0L
        var aggregateBytes = 0L
        ocr.lineChunks.forEachIndexed { index, chunk ->
            val expectedPath = "$RME_BACKUP_OCR_LINES_DIRECTORY/${index.toString().padStart(6, '0')}.jsonl"
            if (chunk.path != expectedPath ||
                chunk.recordCount !in 1..limits.maximumOcrLineChunkRecords ||
                chunk.byteLength !in 1..limits.maximumOcrLineChunkBytes
            ) {
                invalidMetadata("An OCR line chunk descriptor is invalid.")
            }
            aggregateRecords = checkedAdd(aggregateRecords, chunk.recordCount.toLong())
            aggregateBytes = checkedAdd(aggregateBytes, chunk.byteLength)
        }
        if (aggregateRecords != ocr.lineCount.toLong() || aggregateBytes != ocr.lineByteLength) {
            relationshipInvalid("The OCR line chunk totals do not match the OCR summary.")
        }
    }

    fun validateCompleteBackup(
        manifest: BackupManifest,
        folders: List<BackupFolderRecord>,
        documents: List<BackupDocumentRecord>,
        pages: List<BackupPageRecord>,
        sourceAssets: List<BackupSourceAssetRecord>,
        supportedRequiredFeatures: Set<String> = emptySet(),
        limits: BackupFormatLimits = BackupFormatLimits(),
    ) {
        validateCompatibility(manifest, supportedRequiredFeatures, limits)
        if (
            folders.size > limits.maximumFolderCount ||
            documents.size > limits.maximumDocumentCount ||
            pages.size > limits.maximumPageCount ||
            sourceAssets.size > limits.maximumSourceAssetCount
        ) {
            limitExceeded("A metadata record count exceeds configured limits.")
        }

        val foldersById = HashMap<String, BackupFolderRecord>(folders.size)
        folders.forEach { folder ->
            BackupPathValidator.requireStableId(folder.folderId, "folderId")
            requireBoundedText(folder.name, 80, "A folder name is invalid.")
            requireTimestamps(folder.createdAtEpochMillis, folder.modifiedAtEpochMillis)
            if (foldersById.put(folder.folderId, folder) != null) duplicateMetadataId("folder")
        }
        folders.forEach { folder ->
            val parentId = folder.parentFolderId ?: return@forEach
            BackupPathValidator.requireStableId(parentId, "parentFolderId")
            if (parentId == folder.folderId || parentId !in foldersById) {
                relationshipInvalid("A folder parent relationship is invalid.")
            }
        }
        requireAcyclicFolders(foldersById)

        val knownTags = manifest.tags.map { it.tagId }.toSet()
        val documentsById = HashMap<String, BackupDocumentRecord>(documents.size)
        documents.forEach { document ->
            BackupPathValidator.requireStableId(document.documentId, "documentId")
            document.folderId?.let { folderId ->
                BackupPathValidator.requireStableId(folderId, "folderId")
                if (folderId !in foldersById) relationshipInvalid("A document folder relationship is invalid.")
            }
            requireBoundedText(document.title, 120, "A document title is invalid.")
            requireTimestamps(document.createdAtEpochMillis, document.modifiedAtEpochMillis)
            if (document.contentHashVersion <= 0 || (document.contentHashVersion==4 && manifest.formatVersion<7)) invalidMetadata("A content hash version is invalid.")
            document.contentSha256?.let(::requireSha256)
            if (document.pageCount < 0 || document.sourceAssetCount < 0) {
                invalidMetadata("A document count is invalid.")
            }
            validateDocumentProvenance(document)
            validateDocumentOrganization(document, manifest.formatVersion, knownTags)
            if (documentsById.put(document.documentId, document) != null) {
                duplicateMetadataId("document")
            }
        }

        documents.forEach { validatePaperwork(it, manifest, documentsById::get) }

        val pageIds = HashSet<String>(pages.size)
        val pagePositionsByDocument = HashMap<String, MutableSet<Int>>()
        val assetPaths = HashSet<String>()
        val canonicalAssetPaths = HashSet<String>()
        var contentByteLength = 0L
        pages.forEach { page ->
            BackupPathValidator.requireStableId(page.pageId, "pageId")
            BackupPathValidator.requireStableId(page.documentId, "documentId")
            if (!pageIds.add(page.pageId)) duplicateMetadataId("page")
            if (page.documentId !in documentsById) relationshipInvalid("A page document relationship is invalid.")
            if (page.position < 0) invalidMetadata("A page position is invalid.")
            val positions = pagePositionsByDocument.getOrPut(page.documentId) { HashSet() }
            if (!positions.add(page.position)) relationshipInvalid("A document has duplicate page positions.")
            requireSha256(page.sha256)
            requireAssetLength(page.byteLength, limits)
            if (page.width <= 0 || page.height <= 0) invalidMetadata("A page dimension is invalid.")
            if (page.rotationDegrees !in setOf(0, 90, 180, 270)) {
                invalidMetadata("A page rotation is invalid.")
            }
            if (page.brightness !in -100..100 || page.contrast !in -100..100 ||
                (manifest.formatVersion < RME_BACKUP_FORMAT_VERSION_V4 && (page.brightness != 0 || page.contrast != 0))) {
                invalidMetadata("Manual adjustment metadata requires a compatible format and range.")
            }
            validateAnnotations(page,manifest.formatVersion,limits)
            if (page.filterName !in supportedFilters) invalidMetadata("A page filter is unsupported.")
            if (page.sourcePageIndex != null && page.sourcePageIndex < 0) {
                invalidMetadata("A source page index is invalid.")
            }
            BackupPathValidator.requirePageAssetPath(page)
            addAssetPath(page.relativePath, assetPaths, canonicalAssetPaths)
            contentByteLength = checkedAdd(contentByteLength, page.byteLength)
        }

        val sourceIds = HashSet<String>(sourceAssets.size)
        val sourceCountByDocument = HashMap<String, Int>()
        sourceAssets.forEach { source ->
            BackupPathValidator.requireStableId(source.sourceId, "sourceId")
            BackupPathValidator.requireStableId(source.documentId, "documentId")
            if (!sourceIds.add(source.sourceId)) duplicateMetadataId("source asset")
            if (source.documentId !in documentsById) {
                relationshipInvalid("A source asset document relationship is invalid.")
            }
            if (source.role != "ORIGINAL_DOCUMENT" || source.mimeType != "application/pdf") {
                invalidMetadata("A source asset has an unsupported role or MIME type.")
            }
            requireSha256(source.sha256)
            requireAssetLength(source.byteLength, limits)
            source.sourceModifiedAtEpochMillis?.let { requireNonNegative(it, "A source timestamp is invalid.") }
            BackupPathValidator.requireSourceAssetPath(source)
            addAssetPath(source.relativePath, assetPaths, canonicalAssetPaths)
            sourceCountByDocument[source.documentId] =
                (sourceCountByDocument[source.documentId] ?: 0) + 1
            contentByteLength = checkedAdd(contentByteLength, source.byteLength)
        }

        documents.forEach { document ->
            val positions = pagePositionsByDocument[document.documentId].orEmpty()
            if (positions.size != document.pageCount || positions.any { it !in 0 until document.pageCount }) {
                relationshipInvalid("A document page count or position sequence is invalid.")
            }
            if ((sourceCountByDocument[document.documentId] ?: 0) != document.sourceAssetCount) {
                relationshipInvalid("A document source-asset count is invalid.")
            }
        }
        pages.forEach { page ->
            if (page.sourcePageIndex != null && (sourceCountByDocument[page.documentId] ?: 0) == 0) {
                relationshipInvalid("A page source index has no source asset.")
            }
        }

        if (
            manifest.summary.folderCount != folders.size ||
            manifest.summary.documentCount != documents.size ||
            manifest.summary.pageCount != pages.size ||
            manifest.summary.sourceAssetCount != sourceAssets.size ||
            manifest.summary.contentByteLength != contentByteLength
        ) {
            relationshipInvalid("The manifest summary does not match the metadata.")
        }
    }

    internal fun validateDocumentProvenance(document: BackupDocumentRecord) {
        val dateFields = listOf(
            document.documentDateEpochDay,
            document.documentDateProvenance,
            document.documentDateConfidence,
        )
        if (dateFields.any { it != null } && dateFields.any { it == null }) {
            invalidMetadata("Document date provenance is incomplete.")
        }
        document.documentDateProvenance?.let {
            if (it !in setOf("EXPORT_METADATA", "USER_CONFIRMED", "FILE_METADATA")) {
                invalidMetadata("Document date provenance is invalid.")
            }
        }
        document.documentDateConfidence?.let {
            if (it !in setOf("EXACT", "AMBIGUOUS")) invalidMetadata("Document date confidence is invalid.")
        }
        document.originalCreatedAtProvenance?.let {
            if (document.originalCreatedAtEpochMillis == null || it !in setOf("EXPORT_METADATA", "FILE_METADATA")) {
                invalidMetadata("Original creation-time provenance is invalid.")
            }
        }
        document.sourceModifiedAtProvenance?.let {
            if (document.sourceModifiedAtEpochMillis == null || it !in setOf("EXPORT_METADATA", "FILE_METADATA")) {
                invalidMetadata("Source modification-time provenance is invalid.")
            }
        }
        listOf(
            document.originalCreatedAtEpochMillis,
            document.sourceModifiedAtEpochMillis,
            document.importedAtEpochMillis,
        ).filterNotNull().forEach { requireNonNegative(it, "A document timestamp is invalid.") }
        document.sourceProvenanceLabel?.let {
            requireBoundedText(it, 80, "A source provenance label is invalid.")
            if (document.sourceProvenanceKind == null) {
                invalidMetadata("A source provenance label requires a source kind.")
            }
        }
        document.sourceProvenanceKind?.let {
            if (it !in SOURCE_PROVENANCE_KINDS) {
                invalidMetadata("A source provenance kind is invalid.")
            }
        }
    }

    private fun requireAcyclicFolders(foldersById: Map<String, BackupFolderRecord>) {
        val state = HashMap<String, Int>(foldersById.size)
        foldersById.keys.forEach { start ->
            if (state[start] == 2) return@forEach
            val chain = ArrayList<String>()
            var current: String? = start
            while (current != null && state[current] != 2) {
                if (state[current] == 1) relationshipInvalid("The folder hierarchy contains a cycle.")
                state[current] = 1
                chain += current
                current = foldersById[current]?.parentFolderId
            }
            chain.forEach { state[it] = 2 }
        }
    }

    private fun addAssetPath(
        path: String,
        exactPaths: MutableSet<String>,
        canonicalPaths: MutableSet<String>,
    ) {
        if (!exactPaths.add(path) || !canonicalPaths.add(BackupPathValidator.canonicalCollisionKey(path))) {
            throw backupFailure(
                BackupFormatFailure.DUPLICATE_ENTRY,
                "Asset metadata contains duplicate or colliding paths.",
            )
        }
    }

    private fun requireAssetLength(byteLength: Long, limits: BackupFormatLimits) {
        if (byteLength !in 1..limits.maximumSingleAssetBytes) {
            limitExceeded("An asset byte length exceeds configured limits.")
        }
    }

    private fun requireSha256(value: String) {
        if (!sha256.matches(value)) invalidMetadata("A SHA-256 value is invalid.")
    }

    private fun requireCanonicalUuid(value: String) {
        val canonical = runCatching { UUID.fromString(value).toString() }.getOrNull()
        if (canonical != value) invalidMetadata("The backup ID is not a canonical UUID.")
    }

    private fun requireTimestamps(created: Long, modified: Long) {
        if (created < 0 || modified < created) invalidMetadata("A metadata timestamp is invalid.")
    }

    private fun requireNonNegative(value: Long, message: String) {
        if (value < 0) invalidMetadata(message)
    }

    private fun requireBoundedText(value: String, maximumCharacters: Int, message: String) {
        if (value.isBlank() || value.length > maximumCharacters || value.any { it == '\u0000' }) {
            invalidMetadata(message)
        }
    }

    private fun duplicateMetadataId(type: String): Nothing = throw backupFailure(
        BackupFormatFailure.RELATIONSHIP_INVALID,
        "The metadata contains a duplicate $type ID.",
    )

    private fun relationshipInvalid(message: String): Nothing = throw backupFailure(
        BackupFormatFailure.RELATIONSHIP_INVALID,
        message,
    )

    private fun invalidMetadata(message: String): Nothing = throw backupFailure(
        BackupFormatFailure.INVALID_METADATA,
        message,
    )

    private val SOURCE_PROVENANCE_KINDS = setOf(
        "RME_SCAN",
        "GENERIC_PDF",
        "GENERIC_IMAGE",
        "STANDARD_ZIP",
        "CAMSCANNER_EXPORT",
        "MICROSOFT_LENS_EXPORT",
        "ADOBE_SCAN_EXPORT",
        "GENIUS_SCAN_EXPORT",
        "RME_BACKUP",
        "OTHER",
    )
}
