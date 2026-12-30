package org.synapseworks.pageharbor.ocr

import org.synapseworks.pageharbor.image.LocalDocumentCleanupFilter

/** Only for a private OCR decode after the first recognition has relinquished its pixels. */
internal fun cleanPrivateOcrRows(
    width: Int,
    height: Int,
    readRow: (Int, IntArray) -> Unit,
    writeRow: (Int, IntArray) -> Unit,
    ensureActive: () -> Unit,
    workers: Int = LocalDocumentCleanupFilter.workerCount(width, height),
) {
    // Cleanup reads one row above each parallel band. Delay that write to keep
    // the boundary identical to processing into a separate page-sized bitmap.
    val pending = IntArray(width)
    LocalDocumentCleanupFilter.process(
        width, height, readRow,
        writeRow = { y, row ->
            if (y > 0) writeRow(y - 1, pending)
            row.copyInto(pending)
        },
        ensureActive = ensureActive,
        workers = workers,
    )
    ensureActive()
    writeRow(height - 1, pending)
}
