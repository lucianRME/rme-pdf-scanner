package org.synapseworks.pageharbor.quality

import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.SystemClock
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.synapseworks.pageharbor.document.crop.ImportCropProcessor
import org.synapseworks.pageharbor.document.session.*

/** Only the two synthetic camera chart originals, staged privately on a disposable install. */
class CropPipelineTest {
    @Test fun compareOriginals() = runBlocking {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("charts") == "yes")
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext
        check(app.packageName.endsWith(".phase2test"))
        val processor = ImportCropProcessor(app)
        fun digest(file: File) = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
        for (code in listOf(26,27)) {
            val file = File(app.cacheDir,"shared-pdfs/chart-$code.jpg")
            val hash = digest(file)
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
            val page = DocumentPage(DocumentPageId(1),DocumentResource(uri.toString(),
                DocumentResourceOwnership.USER_OR_EXTERNAL),DocumentSourceCategory.SCAN,
                imageMetadata = DocumentImageMetadata(file.length(),3024,4032))
            repeat(6) { run ->
                val dir = processor.begin()
                try {
                    val start = SystemClock.elapsedRealtime()
                    val source = processor.analyze(dir,page)
                    val crop = requireNotNull(source.proposal)
                    val preview = requireNotNull(source.initialPreview)
                    val shown = SystemClock.elapsedRealtime()
                    val output = processor.prepare(dir,page,source,crop)
                    val end = SystemClock.elapsedRealtime()
                    val result = File(requireNotNull(output.source.ownedTemporaryFile).path)
                    val expected = crop.outputSize(3024,4032)
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(result.path,bounds)
                    check(expected == (bounds.outWidth to bounds.outHeight))
                    if (run == 0) {
                        preview.file.copyTo(File(app.cacheDir,"chart-$code-preview.jpg"),true)
                        result.copyTo(File(app.cacheDir,"chart-$code-result.jpg"),true)
                    }
                    inst.sendStatus(0,Bundle().apply {
                        putString("chart_$code", "${shown-start},${end-shown},${expected.first},${expected.second},${result.length()}")
                    })
                } finally { processor.finish(dir,emptySet()) }
                check(!dir.exists())
                Assert.assertArrayEquals(hash,digest(file))
            }
        }
    }
}
