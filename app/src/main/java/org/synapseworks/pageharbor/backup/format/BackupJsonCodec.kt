package org.synapseworks.pageharbor.backup.format

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

object BackupJsonCodec {
    private fun invalidOrganizationJson(): Nothing = throw backupFailure(
        BackupFormatFailure.INVALID_JSON, "The tag or favorite metadata is invalid.",
    )

    fun writeManifest(
        manifest: BackupManifest,
        destination: OutputStream,
        limits: BackupFormatLimits = BackupFormatLimits(),
    ) {
        val output = BoundedManifestOutput(destination, limits.maximumManifestBytes)
        output.append('{')
        output.append("\"formatVersion\":").append(manifest.formatVersion)
        output.append(",\"minimumReaderVersion\":").append(manifest.minimumReaderVersion)
        output.append(",\"requiredFeatures\":[")
        manifest.requiredFeatures.forEachIndexed { index, feature ->
            if (index > 0) output.append(',')
            output.append(jsonString(feature))
        }
        output.append(']')
        output.append(",\"backupId\":").append(jsonString(manifest.backupId))
        output.append(",\"createdAtEpochMillis\":").append(manifest.createdAtEpochMillis)
        output.append(",\"producer\":{")
        output.append("\"applicationId\":").append(jsonString(manifest.producer.applicationId))
        output.append(",\"versionName\":").append(jsonString(manifest.producer.versionName))
        output.append(",\"versionCode\":").append(manifest.producer.versionCode)
        output.append('}')
        output.append(",\"summary\":{")
        output.append("\"folderCount\":").append(manifest.summary.folderCount)
        output.append(",\"documentCount\":").append(manifest.summary.documentCount)
        output.append(",\"pageCount\":").append(manifest.summary.pageCount)
        output.append(",\"sourceAssetCount\":").append(manifest.summary.sourceAssetCount)
        output.append(",\"contentByteLength\":").append(manifest.summary.contentByteLength)
        output.append('}')
        output.append(",\"metadata\":{")
        output.append("\"folders\":").append(jsonString(manifest.metadata.folders))
        output.append(",\"documents\":").append(jsonString(manifest.metadata.documents))
        output.append(",\"pages\":").append(jsonString(manifest.metadata.pages))
        output.append(",\"sourceAssets\":").append(jsonString(manifest.metadata.sourceAssets))
        output.append('}')
        manifest.ocr?.let { ocr ->
            output.append(",\"ocr\":{")
            output.append("\"documentStatesPath\":").append(jsonString(ocr.documentStatesPath))
            output.append(",\"pageStatesPath\":").append(jsonString(ocr.pageStatesPath))
            output.append(",\"artifactsPath\":").append(jsonString(ocr.artifactsPath))
            output.append(",\"correctionsPath\":").append(jsonString(ocr.correctionsPath))
            output.append(",\"documentStateCount\":").append(ocr.documentStateCount)
            output.append(",\"pageStateCount\":").append(ocr.pageStateCount)
            output.append(",\"artifactCount\":").append(ocr.artifactCount)
            output.append(",\"correctionCount\":").append(ocr.correctionCount)
            output.append(",\"lineCount\":").append(ocr.lineCount)
            output.append(",\"lineByteLength\":").append(ocr.lineByteLength)
            output.append(",\"lineChunks\":[")
            ocr.lineChunks.forEachIndexed { index, chunk ->
                if (index > 0) output.append(',')
                output.append('{')
                output.append("\"path\":").append(jsonString(chunk.path))
                output.append(",\"recordCount\":").append(chunk.recordCount)
                output.append(",\"byteLength\":").append(chunk.byteLength)
                output.append('}')
            }
            output.append("]}")
        }
        if (manifest.formatVersion >= RME_BACKUP_FORMAT_VERSION_V8) {
            output.append(",\"tags\":[")
            manifest.tags.forEachIndexed { index, tag ->
                if (index > 0) output.append(',')
                output.append("{\"tagId\":").append(jsonString(tag.tagId))
                output.append(",\"name\":").append(jsonString(tag.name)).append('}')
            }
            output.append(']')
        }
        output.append(",\"integrity\":{")
        output.append("\"algorithm\":").append(jsonString(manifest.integrity.algorithm))
        output.append(",\"checksumsEntry\":").append(jsonString(manifest.integrity.checksumsEntry))
        output.append("}}")
    }

    fun readManifest(
        source: InputStream,
        limits: BackupFormatLimits = BackupFormatLimits(),
    ): BackupManifest {
        val bytes = readBounded(source, limits.maximumManifestBytes, "The manifest is too large.")
        val root = parseJsonObject(decodeStrictUtf8(bytes), limits)
        val producer = root.requiredObject("producer")
        val summary = root.requiredObject("summary")
        val metadata = root.requiredObject("metadata")
        val integrity = root.requiredObject("integrity")
        val ocr = root.fields["ocr"]?.let { value ->
            val objectValue = value as? JsonObject ?: throw backupFailure(
                BackupFormatFailure.INVALID_JSON,
                "The OCR manifest section is invalid.",
            )
            decodeOcrManifest(objectValue)
        }
        val requiredFeatures = root.requiredArray("requiredFeatures").values.map { value ->
            (value as? JsonString)?.value
                ?: throw backupFailure(
                    BackupFormatFailure.INVALID_JSON,
                    "Every required feature must be a string.",
                )
        }
        return BackupManifest(
            formatVersion = root.requiredInt("formatVersion"),
            minimumReaderVersion = root.requiredInt("minimumReaderVersion"),
            requiredFeatures = requiredFeatures.toList(),
            backupId = root.requiredString("backupId"),
            createdAtEpochMillis = root.requiredLong("createdAtEpochMillis"),
            producer = BackupProducer(
                applicationId = producer.requiredString("applicationId"),
                versionName = producer.requiredString("versionName"),
                versionCode = producer.requiredInt("versionCode"),
            ),
            summary = BackupSummary(
                folderCount = summary.requiredInt("folderCount"),
                documentCount = summary.requiredInt("documentCount"),
                pageCount = summary.requiredInt("pageCount"),
                sourceAssetCount = summary.requiredInt("sourceAssetCount"),
                contentByteLength = summary.requiredLong("contentByteLength"),
            ),
            metadata = BackupMetadataPaths(
                folders = metadata.requiredString("folders"),
                documents = metadata.requiredString("documents"),
                pages = metadata.requiredString("pages"),
                sourceAssets = metadata.requiredString("sourceAssets"),
            ),
            integrity = BackupIntegrity(
                algorithm = integrity.requiredString("algorithm"),
                checksumsEntry = integrity.requiredString("checksumsEntry"),
            ),
            ocr = ocr,
            tags = if (root.requiredInt("formatVersion") >= RME_BACKUP_FORMAT_VERSION_V8 || "tags" in root.fields) {
                val values = root.requiredArray("tags").values
                if (values.size > 256) invalidOrganizationJson()
                values.map { value ->
                    val tag = value as? JsonObject ?: invalidOrganizationJson()
                    BackupTagRecord(tag.requiredString("tagId"), tag.requiredString("name"))
                }
            } else emptyList(),
        )
    }

    fun writeFolders(
        records: Sequence<BackupFolderRecord>,
        destination: OutputStream,
        limits: BackupFormatLimits = BackupFormatLimits(),
    ): Int = writeJsonLines(
        records = records,
        destination = destination,
        maximumRecords = limits.maximumFolderCount,
        limits = limits,
        encode = ::encodeFolder,
    )

    fun readFolders(
        source: InputStream,
        limits: BackupFormatLimits = BackupFormatLimits(),
        accept: (BackupFolderRecord) -> Unit,
    ): Int = readJsonLines(source, limits.maximumFolderCount, limits, ::decodeFolder, accept)

    fun writeDocuments(
        records: Sequence<BackupDocumentRecord>,
        destination: OutputStream,
        limits: BackupFormatLimits = BackupFormatLimits(),
    ): Int = writeJsonLines(
        records = records,
        destination = destination,
        maximumRecords = limits.maximumDocumentCount,
        limits = limits,
        encode = ::encodeDocument,
    )

    fun readDocuments(
        source: InputStream,
        limits: BackupFormatLimits = BackupFormatLimits(),
        accept: (BackupDocumentRecord) -> Unit,
    ): Int = readJsonLines(source, limits.maximumDocumentCount, limits, ::decodeDocument, accept)

    fun writePages(
        records: Sequence<BackupPageRecord>,
        destination: OutputStream,
        limits: BackupFormatLimits = BackupFormatLimits(),
    ): Int = writeJsonLines(
        records = records,
        destination = destination,
        maximumRecords = limits.maximumPageCount,
        limits = limits,
        encode = ::encodePage,
    )

    fun readPages(
        source: InputStream,
        limits: BackupFormatLimits = BackupFormatLimits(),
        accept: (BackupPageRecord) -> Unit,
    ): Int = readJsonLines(source, limits.maximumPageCount, limits, ::decodePage, accept)

    fun writeSourceAssets(
        records: Sequence<BackupSourceAssetRecord>,
        destination: OutputStream,
        limits: BackupFormatLimits = BackupFormatLimits(),
    ): Int = writeJsonLines(
        records = records,
        destination = destination,
        maximumRecords = limits.maximumSourceAssetCount,
        limits = limits,
        encode = ::encodeSourceAsset,
    )

    fun readSourceAssets(
        source: InputStream,
        limits: BackupFormatLimits = BackupFormatLimits(),
        accept: (BackupSourceAssetRecord) -> Unit,
    ): Int = readJsonLines(
        source,
        limits.maximumSourceAssetCount,
        limits,
        ::decodeSourceAsset,
        accept,
    )

    private fun decodeOcrManifest(root: JsonObject): BackupOcrManifest = BackupOcrManifest(
        documentStatesPath = root.requiredString("documentStatesPath"),
        pageStatesPath = root.requiredString("pageStatesPath"),
        artifactsPath = root.requiredString("artifactsPath"),
        correctionsPath = root.requiredString("correctionsPath"),
        documentStateCount = root.requiredInt("documentStateCount"),
        pageStateCount = root.requiredInt("pageStateCount"),
        artifactCount = root.requiredInt("artifactCount"),
        correctionCount = root.requiredInt("correctionCount"),
        lineCount = root.requiredInt("lineCount"),
        lineByteLength = root.requiredLong("lineByteLength"),
        lineChunks = root.requiredArray("lineChunks").values.map { value ->
            val chunk = value as? JsonObject ?: throw backupFailure(
                BackupFormatFailure.INVALID_JSON,
                "An OCR line chunk descriptor is invalid.",
            )
            BackupOcrLineChunkDescriptor(
                path = chunk.requiredString("path"),
                recordCount = chunk.requiredInt("recordCount"),
                byteLength = chunk.requiredLong("byteLength"),
            )
        },
    )

    internal fun encodeFolder(record: BackupFolderRecord): String = buildString {
        append('{')
        append("\"folderId\":").append(jsonString(record.folderId))
        append(",\"name\":").append(jsonString(record.name))
        append(",\"parentFolderId\":").append(nullableJsonString(record.parentFolderId))
        append(",\"createdAtEpochMillis\":").append(record.createdAtEpochMillis)
        append(",\"modifiedAtEpochMillis\":").append(record.modifiedAtEpochMillis)
        append('}')
    }

    internal fun decodeFolder(line: String, limits: BackupFormatLimits): BackupFolderRecord {
        val root = parseJsonObject(line, limits)
        return BackupFolderRecord(
            folderId = root.requiredString("folderId"),
            name = root.requiredString("name"),
            parentFolderId = root.requiredNullableString("parentFolderId"),
            createdAtEpochMillis = root.requiredLong("createdAtEpochMillis"),
            modifiedAtEpochMillis = root.requiredLong("modifiedAtEpochMillis"),
        )
    }

    internal fun encodeDocument(record: BackupDocumentRecord): String = buildString {
        append('{')
        append("\"documentId\":").append(jsonString(record.documentId))
        append(",\"folderId\":").append(nullableJsonString(record.folderId))
        append(",\"title\":").append(jsonString(record.title))
        append(",\"createdAtEpochMillis\":").append(record.createdAtEpochMillis)
        append(",\"modifiedAtEpochMillis\":").append(record.modifiedAtEpochMillis)
        append(",\"contentHashVersion\":").append(record.contentHashVersion)
        append(",\"contentSha256\":").append(nullableJsonString(record.contentSha256))
        append(",\"pageCount\":").append(record.pageCount)
        append(",\"sourceAssetCount\":").append(record.sourceAssetCount)
        append(",\"documentDateEpochDay\":").append(record.documentDateEpochDay ?: "null")
        append(",\"documentDateProvenance\":").append(nullableJsonString(record.documentDateProvenance))
        append(",\"documentDateConfidence\":").append(nullableJsonString(record.documentDateConfidence))
        append(",\"originalCreatedAtEpochMillis\":").append(record.originalCreatedAtEpochMillis ?: "null")
        append(",\"originalCreatedAtProvenance\":").append(nullableJsonString(record.originalCreatedAtProvenance))
        append(",\"sourceModifiedAtEpochMillis\":").append(record.sourceModifiedAtEpochMillis ?: "null")
        append(",\"sourceModifiedAtProvenance\":").append(nullableJsonString(record.sourceModifiedAtProvenance))
        append(",\"importedAtEpochMillis\":").append(record.importedAtEpochMillis ?: "null")
        append(",\"sourceProvenanceKind\":").append(nullableJsonString(record.sourceProvenanceKind))
        append(",\"sourceProvenanceLabel\":").append(nullableJsonString(record.sourceProvenanceLabel))
        append(",\"favorite\":").append(record.favorite)
        append(",\"tagIds\":[")
        record.tagIds.forEachIndexed { index, id ->
            if (index > 0) append(',')
            append(jsonString(id))
        }
        append(']')
        if (record.relatedIds.isNotEmpty()) {
            append(",\"relatedIds\":[")
            record.relatedIds.forEachIndexed { index, id ->
                if (index > 0) append(',')
                append(jsonString(id))
            }
            append(']')
        }
        append('}')
    }

    internal fun decodeDocument(line: String, limits: BackupFormatLimits): BackupDocumentRecord {
        val root = parseJsonObject(line, limits)
        return BackupDocumentRecord(
            documentId = root.requiredString("documentId"),
            folderId = root.requiredNullableString("folderId"),
            title = root.requiredString("title"),
            createdAtEpochMillis = root.requiredLong("createdAtEpochMillis"),
            modifiedAtEpochMillis = root.requiredLong("modifiedAtEpochMillis"),
            contentHashVersion = root.requiredInt("contentHashVersion"),
            contentSha256 = root.requiredNullableString("contentSha256"),
            pageCount = root.requiredInt("pageCount"),
            sourceAssetCount = root.requiredInt("sourceAssetCount"),
            documentDateEpochDay = root.optionalNullableLong("documentDateEpochDay"),
            documentDateProvenance = root.optionalNullableString("documentDateProvenance"),
            documentDateConfidence = root.optionalNullableString("documentDateConfidence"),
            originalCreatedAtEpochMillis = root.optionalNullableLong("originalCreatedAtEpochMillis"),
            originalCreatedAtProvenance = root.optionalNullableString("originalCreatedAtProvenance"),
            sourceModifiedAtEpochMillis = root.optionalNullableLong("sourceModifiedAtEpochMillis"),
            sourceModifiedAtProvenance = root.optionalNullableString("sourceModifiedAtProvenance"),
            importedAtEpochMillis = root.optionalNullableLong("importedAtEpochMillis"),
            sourceProvenanceKind = root.optionalNullableString("sourceProvenanceKind"),
            sourceProvenanceLabel = root.optionalNullableString("sourceProvenanceLabel"),
            favorite = if ("favorite" in root.fields) root.requiredBoolean("favorite") else false,
            tagIds = if ("tagIds" in root.fields) {
                val values = root.requiredArray("tagIds").values
                if (values.size > 32) invalidOrganizationJson()
                values.map { (it as? JsonString)?.value ?: invalidOrganizationJson() }
            } else emptyList(),
            relatedIds = if ("relatedIds" in root.fields) {
                val ids = root.requiredArray("relatedIds").values
                if (ids.size > 32) invalidOrganizationJson()
                ids.map { (it as? JsonString)?.value ?: invalidOrganizationJson() }
            } else emptyList(),
            organizationMetadataPresent = "favorite" in root.fields && "tagIds" in root.fields,

        )
    }

    internal fun encodePage(record: BackupPageRecord): String = buildString {
        append('{')
        append("\"pageId\":").append(jsonString(record.pageId))
        append(",\"documentId\":").append(jsonString(record.documentId))
        append(",\"position\":").append(record.position)
        append(",\"relativePath\":").append(jsonString(record.relativePath))
        append(",\"mimeType\":").append(jsonString(record.mimeType))
        append(",\"sha256\":").append(jsonString(record.sha256))
        append(",\"byteLength\":").append(record.byteLength)
        append(",\"width\":").append(record.width)
        append(",\"height\":").append(record.height)
        append(",\"rotationDegrees\":").append(record.rotationDegrees)
        append(",\"filterName\":").append(jsonString(record.filterName))
        append(",\"ocrText\":").append(nullableJsonString(record.ocrText))
        append(",\"ocrError\":").append(nullableJsonString(record.ocrError))
        append(",\"brightness\":").append(record.brightness)
        append(",\"contrast\":").append(record.contrast)
        append(",\"annotations\":").append(jsonString(record.annotations))
        append(",\"paperSize\":").append(jsonString(record.paperSize))
        append(",\"sourcePageIndex\":").append(record.sourcePageIndex ?: "null")
        append('}')
    }

    internal fun decodePage(line: String, limits: BackupFormatLimits): BackupPageRecord {
        val root = parseJsonObject(line, limits)
        return BackupPageRecord(
            pageId = root.requiredString("pageId"),
            documentId = root.requiredString("documentId"),
            position = root.requiredInt("position"),
            relativePath = root.requiredString("relativePath"),
            mimeType = root.requiredString("mimeType"),
            sha256 = root.requiredString("sha256"),
            byteLength = root.requiredLong("byteLength"),
            width = root.requiredInt("width"),
            height = root.requiredInt("height"),
            rotationDegrees = root.requiredInt("rotationDegrees"),
            filterName = root.requiredString("filterName"),
            ocrText = root.requiredNullableString("ocrText"),
            ocrError = root.requiredNullableString("ocrError"),
            sourcePageIndex = root.optionalNullableInt("sourcePageIndex"),
            brightness = root.optionalNullableInt("brightness") ?: 0,
            contrast = root.optionalNullableInt("contrast") ?: 0,
            annotations = if("annotations" in root.fields)root.requiredString("annotations")else "",
            paperSize = if("paperSize" in root.fields)root.requiredString("paperSize")else "",
        )
    }

    internal fun encodeSourceAsset(record: BackupSourceAssetRecord): String = buildString {
        append('{')
        append("\"sourceId\":").append(jsonString(record.sourceId))
        append(",\"documentId\":").append(jsonString(record.documentId))
        append(",\"role\":").append(jsonString(record.role))
        append(",\"relativePath\":").append(jsonString(record.relativePath))
        append(",\"mimeType\":").append(jsonString(record.mimeType))
        append(",\"sha256\":").append(jsonString(record.sha256))
        append(",\"byteLength\":").append(record.byteLength)
        append(",\"sourceModifiedAtEpochMillis\":")
            .append(record.sourceModifiedAtEpochMillis ?: "null")
        append(",\"matchesCurrentRevision\":").append(record.matchesCurrentRevision)
        append('}')
    }

    internal fun decodeSourceAsset(line: String, limits: BackupFormatLimits): BackupSourceAssetRecord {
        val root = parseJsonObject(line, limits)
        return BackupSourceAssetRecord(
            sourceId = root.requiredString("sourceId"),
            documentId = root.requiredString("documentId"),
            role = root.requiredString("role"),
            relativePath = root.requiredString("relativePath"),
            mimeType = root.requiredString("mimeType"),
            sha256 = root.requiredString("sha256"),
            byteLength = root.requiredLong("byteLength"),
            sourceModifiedAtEpochMillis = root.requiredNullableLong("sourceModifiedAtEpochMillis"),
            matchesCurrentRevision = root.requiredBoolean("matchesCurrentRevision"),
        )
    }

    private fun <T> writeJsonLines(
        records: Sequence<T>,
        destination: OutputStream,
        maximumRecords: Int,
        limits: BackupFormatLimits,
        encode: (T) -> String,
    ): Int {
        var count = 0
        var totalBytes = 0L
        records.forEach { record ->
            count += 1
            if (count > maximumRecords) limitExceeded("A metadata record count exceeds its limit.")
            val bytes = encode(record).toByteArray(StandardCharsets.UTF_8)
            if (bytes.size > limits.maximumJsonLineBytes) limitExceeded("A JSONL record is too large.")
            totalBytes = checkedAdd(totalBytes, bytes.size.toLong() + 1L)
            if (totalBytes > limits.maximumMetadataEntryBytes) {
                limitExceeded("A metadata stream is too large.")
            }
            destination.write(bytes)
            destination.write('\n'.code)
        }
        return count
    }

    private fun <T> readJsonLines(
        source: InputStream,
        maximumRecords: Int,
        limits: BackupFormatLimits,
        decode: (String, BackupFormatLimits) -> T,
        accept: (T) -> Unit,
    ): Int {
        val line = ByteArrayOutputStream(minOf(8 * 1024, limits.maximumJsonLineBytes))
        val buffer = ByteArray(8 * 1024)
        var totalBytes = 0L
        var recordCount = 0

        fun consumeLine() {
            var bytes = line.toByteArray()
            line.reset()
            if (bytes.isNotEmpty() && bytes.last() == '\r'.code.toByte()) {
                bytes = bytes.copyOf(bytes.size - 1)
            }
            if (bytes.isEmpty()) return
            recordCount += 1
            if (recordCount > maximumRecords) limitExceeded("A metadata record count exceeds its limit.")
            accept(decode(decodeStrictUtf8(bytes), limits))
        }

        while (true) {
            val count = source.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            totalBytes = checkedAdd(totalBytes, count.toLong())
            if (totalBytes > limits.maximumMetadataEntryBytes) {
                limitExceeded("A metadata stream is too large.")
            }
            for (index in 0 until count) {
                if (buffer[index] == '\n'.code.toByte()) {
                    consumeLine()
                } else {
                    if (line.size() >= limits.maximumJsonLineBytes) {
                        limitExceeded("A JSONL record is too large.")
                    }
                    line.write(buffer[index].toInt())
                }
            }
        }
        if (line.size() > 0) consumeLine()
        return recordCount
    }

    private fun readBounded(source: InputStream, maximumBytes: Int, message: String): ByteArray {
        val destination = ByteArrayOutputStream(minOf(8 * 1024, maximumBytes))
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val count = source.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            if (total > maximumBytes - count) limitExceeded(message)
            destination.write(buffer, 0, count)
            total += count
        }
        return destination.toByteArray()
    }
}

private class BoundedManifestOutput(
    private val destination: OutputStream,
    private val maximumBytes: Int,
) {
    private var byteCount = 0

    fun append(value: Char): BoundedManifestOutput = append(value.toString())

    fun append(value: Int): BoundedManifestOutput = append(value.toString())

    fun append(value: Long): BoundedManifestOutput = append(value.toString())

    fun append(value: String): BoundedManifestOutput {
        val bytes = value.toByteArray(StandardCharsets.UTF_8)
        if (byteCount > maximumBytes - bytes.size) limitExceeded("The manifest is too large.")
        destination.write(bytes)
        byteCount += bytes.size
        return this
    }
}

internal fun checkedAdd(left: Long, right: Long): Long {
    if (right > 0 && left > Long.MAX_VALUE - right) limitExceeded("A byte count overflowed.")
    return left + right
}

internal fun limitExceeded(message: String): Nothing = throw backupFailure(
    BackupFormatFailure.LIMIT_EXCEEDED,
    message,
)
