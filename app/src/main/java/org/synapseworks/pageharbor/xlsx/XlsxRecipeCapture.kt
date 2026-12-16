package org.synapseworks.pageharbor.xlsx

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import java.util.UUID
import org.synapseworks.pageharbor.workflow.*

/** The queue preview describes the frozen workbook; it is deliberately not an Office renderer. */
internal fun captureXlsxRecipe(root:File,prepared:XlsxPrepared,check:()->Unit):WorkflowCaptureResult {
    check();require(prepared.book.problem()==null&&prepared.digest.second in 1..XLSX_MAX)
    val directory=File(root,"capture-${UUID.randomUUID()}");require(directory.mkdir());var retained=false
    try {
        require(root.usableSpace>=32L*1024*1024)
        require(workflowDigest(prepared.file.inputStream(),XLSX_MAX,check)==prepared.digest)
        val output=File(directory,"reviewed.xlsx")
        prepared.file.inputStream().use{input->output.outputStream().use{out->val b=ByteArray(65536);while(true){check();val n=input.read(b);if(n<0)break;out.write(b,0,n)}}}
        check();require(workflowDigest(output.inputStream(),XLSX_MAX,check)==prepared.digest)
        val preview=File(directory,"summary.pdf")
        // Android's PDF writer can exceed the queue budget with either an embedded
        // font or glyph outlines. Use a standard PDF font for these fixed ASCII labels.
        val sheets = prepared.book.tables.size + 1 + if (prepared.book.expenses.isEmpty()) 0 else 2
        PDDocument().use { pdf ->
            val page = PDPage(PDRectangle.LETTER)
            pdf.addPage(page)
            PDPageContentStream(pdf, page).use { stream ->
                fun label(text: String, y: Float, size: Float = 12f) {
                    check()
                    stream.beginText()
                    stream.setFont(PDType1Font.HELVETICA, size)
                    stream.newLineAtOffset(36f, page.mediaBox.height - y)
                    stream.showText(text)
                    stream.endText()
                }
                label("Reviewed workbook", 60f, 18f)
                label("$sheets worksheets; ${prepared.book.tables.size} tables; ${prepared.book.expenses.size} receipts.", 100f)
                label("Values, types, sources and totals were reviewed before capture.", 124f)
                label("This summary is not a spreadsheet rendering.", 148f)
                label("Queued XLSX bytes and settings are frozen.", 172f)
            }
            pdf.save(preview)
        }
        require(preview.length() in 1..65536);check();retained=true
        return WorkflowCaptureResult(directory,output,preview,prepared.digest.first,prepared.digest.second,workflowDigest(preview.inputStream(),65536,check).first,prepared.guards.toList())
    }finally{if(!retained)directory.deleteRecursively()}
}
