package org.synapseworks.pageharbor.validation

import android.app.*
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModelProvider
import java.io.File
import org.synapseworks.pageharbor.*
import org.synapseworks.pageharbor.document.*
import org.synapseworks.pageharbor.document.session.*
import org.synapseworks.pageharbor.image.*

/** Fixed synthetic input; this validation source and fixture are absent from production. */
internal var creaseStainSmokeStage="input"
internal fun Instrumentation.creaseStain(){
    val app=targetContext.applicationContext as Application
    val root=File(app.cacheDir,"shared-pdfs/m26-optimized").apply{mkdirs()}
    val source=File(root,"source.png").apply{writeBytes(app.assets.open("m26/combined-source.png").use{it.readBytes()})}
    val before=source.readBytes()
    val activity=startActivitySync(Intent(app,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))as MainActivity
    val vm=ViewModelProvider(activity)[PageHarborSessionViewModel::class.java]
    fun until(block:()->Boolean){val end=SystemClock.uptimeMillis()+40000;while(SystemClock.uptimeMillis()<end){if(block())return;SystemClock.sleep(100)};error("M26 validation timeout")}
    val ui = org.synapseworks.pageharbor.workflow.WorkflowSystemUi(this)
    fun click(text: String, prefix: Boolean = false) {
        creaseStainSmokeStage = "control:$text"
        ui.click(text, prefix = prefix, timeoutMs = 40000)
    }
    fun openEnhancement() {
        // Applying or cancelling dismisses the Edit sheet.
        click("Edit")
        click("Crease & stain removal")
        click("Strong")
    }
    try{
        runOnMainSync{activity.installDocumentSessionForTest(DocumentSession(listOf(DocumentPage(DocumentPageId(1),
            DocumentResource(FileProvider.getUriForFile(app,"${app.packageName}.fileprovider",source).toString(),DocumentResourceOwnership.USER_OR_EXTERNAL),DocumentSourceCategory.SCAN,
            imageMetadata=DocumentImageMetadata(source.length(),512,384),adjustments=ManualImageAdjustments(-10,15)))))}
        val original=vm.documentSession
        openEnhancement()
        creaseStainSmokeStage="preview-ready"
        until{ui.node{it.text?.toString()==app.getString(R.string.scan_preview_loading)}==null}
        check(ui.node{it.text?.toString()==app.getString(R.string.scan_preview_unavailable)}==null)
        val screenshot=uiAutomation.takeScreenshot()
        try{File(app.getExternalFilesDir(null),"m26-evidence").apply{mkdirs()}.let{File(it,"optimized-preview.png").outputStream().use{out->check(screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out))}}}finally{screenshot.recycle()}
        click("Show before");click("Cancel");check(vm.documentSession==original)
        openEnhancement();click(app.getString(R.string.manual_apply));until{vm.documentPages.single().filter==DocumentFilter.CREASE_STAIN_STRONG_V1&&!vm.historyState.busy}
        click("Undo ",true);until{vm.documentSession==original&&!vm.historyState.busy}
        openEnhancement();click(app.getString(R.string.manual_apply));until{vm.documentPages.single().filter==DocumentFilter.CREASE_STAIN_STRONG_V1&&!vm.historyState.busy}
        creaseStainSmokeStage="frozen-export"
        val snapshot=vm.documentSession
        val pixels=BitmapFactory.decodeFile(source.path);val data=IntArray(pixels.width*pixels.height);pixels.getPixels(data,0,pixels.width,0,0,pixels.width,pixels.height);pixels.recycle()
        val adjusted=DocumentImageFilterEngine.apply(ArgbImage(512,384,data),DocumentFilter.CREASE_STAIN_STRONG_V1,ManualImageAdjustments(-10,15))
        check(!adjusted.pixels.contentEquals(data))
        kotlinx.coroutines.runBlocking {
            val result=recomposeNormalPdf(app,(normalPdfExportPlan(snapshot)as NormalPdfExportPlan.RecomposeFromPages).pages)as NormalPdfRecompositionResult.Ready
            try{File(app.getExternalFilesDir(null),"m26-evidence").apply{mkdirs()}.let{result.file.copyTo(File(it,"optimized.pdf"),true)}}finally{deleteNormalPdfRecomposition(result.file)}
        }
        // A review captured before a source/session mutation may never retarget its Apply.
        creaseStainSmokeStage="stale-review"
        val reviewed=vm.documentPages.single();val revision=vm.documentRevision
        runOnMainSync{vm.rotatePageClockwise(1);check(!vm.applyReviewedCreaseStain(reviewed,revision,DocumentFilter.CREASE_STAIN_LOW_V1,vm.documentOwnerToken))}
        check(before.contentEquals(source.readBytes()))
    }catch(error:Throwable){
        runCatching{val bitmap=uiAutomation.takeScreenshot();try{File(app.getExternalFilesDir(null),"m26-evidence").apply{mkdirs()}.let{File(it,"optimized-failure.png").outputStream().use{out->bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out)}}}finally{bitmap.recycle()}}
        throw error
    }finally{runOnMainSync{vm.clearScan();activity.finish()};root.deleteRecursively()}
}
