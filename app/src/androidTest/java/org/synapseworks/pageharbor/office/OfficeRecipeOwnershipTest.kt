package org.synapseworks.pageharbor.office

import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.junit.Test
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.synapseworks.pageharbor.BuildConfig
import org.synapseworks.pageharbor.workflow.*

class OfficeRecipeOwnershipTest {
    private val app get()=InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun unknownProviderCannotCreateOfferOrAcquireRecipeSourceGrant() {
        assumeTrue(BuildConfig.M35_OFFICE_ENABLED)
        val source=File(app.cacheDir,"shared-pdfs/offer-${UUID.randomUUID()}.docx").apply{parentFile!!.mkdirs();writeText("synthetic unsupported source")}
        val output=File(app.cacheDir,"offer-${UUID.randomUUID()}.pdf").apply{writeText("synthetic bounded output")}
        val uri=FileProvider.getUriForFile(app,"${app.packageName}.fileprovider",source)
        val before=app.contentResolver.persistedUriPermissions.map{it.uri.toString()}.toSet()
        try {
            OfficeSource.open(app,uri,"docx",{}).use { acquired->
                assertFalse(WorkflowDestination(app).localSource(uri,acquired.descriptor))
                assertThrows(IllegalArgumentException::class.java) {
                    OfficeRecipeOffers.create(app,UUID.randomUUID().toString(),acquired,OfficeOutput(output,officeDigest(output) {},1,UUID.randomUUID().toString())) {}
                }
                assertEquals("synthetic unsupported source",source.readText())
            }
            assertEquals(before,app.contentResolver.persistedUriPermissions.map{it.uri.toString()}.toSet())
        } finally { source.delete();output.delete() }
    }
    @Test fun staleAndForeignOffersCannotBeClaimed() {
        assertNull(OfficeRecipeOffers.claim(UUID.randomUUID().toString(),UUID.randomUUID().toString()))
        OfficeRecipeOffers.discard(UUID.randomUUID().toString())
    }
    @Test fun unprovisionedReaderPreservesOfficeMetadataAndFiles() {
        org.junit.Assume.assumeFalse(BuildConfig.M35_OFFICE_ENABLED)
        val root=File(app.noBackupFilesDir,"office-reader-${UUID.randomUUID()}").apply{mkdirs()}
        try {
            // A supported queue is readable even when its Office runtime is unavailable.
            // Only a job owns the frozen file. A recipe alone cannot retain an orphan.
            val recipe = WorkflowRecipe(UUID.randomUUID().toString(), label = "Synthetic", preset = WorkflowPreset.OFFICE)
            val bytes = "synthetic retained bytes".toByteArray()
            val job = WorkflowJob(
                id = UUID.randomUUID().toString(), recipeId = recipe.id, recipeVersion = recipe.version,
                name = "Synthetic.pdf", preset = recipe.preset, tree = null, revision = 1,
                owner = "synthetic", duplicateKey = "fixture", capturedAt = "2026-01-01T00:00:00Z",
                zone = "UTC", counter = 1, bytes = bytes.size.toLong(),
                digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
                    .joinToString("") { "%02x".format(it) },
                sourceGuards = listOf(WorkflowSourceGuard("content://synthetic/office", 1, 2)),
            )
            val expected = WorkflowData(listOf(recipe), listOf(job))
            val writer = WorkflowStore(root)
            try {
                writer.pdf(job.id).writeBytes(bytes)
                writer.commit(expected)
            } finally { writer.close() }

            val reader = WorkflowStore(root)
            try {
                assertTrue(reader.healthy)
                assertFalse(reader.data.recipes.single().preset.available)
                assertEquals(expected, reader.data)
                assertArrayEquals(bytes, reader.pdf(job.id).readBytes())
            } finally { reader.close() }
        } finally { root.deleteRecursively() }
    }

    @Test fun unknownQueueVersionPreservesMetadataAndFiles() {
        val root = File(app.noBackupFilesDir, "unknown-reader-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val file = File(root, "${UUID.randomUUID()}.pdf").apply { writeText("synthetic retained bytes") }
            val metadata = File(root, "queue.json").apply {
                writeText("""{"version":999,"recipes":[],"jobs":[],"grants":[]}""")
            }
            val bytes = metadata.readBytes()
            val reader = WorkflowStore(root)
            try {
                assertFalse(reader.healthy)
                assertArrayEquals(bytes, metadata.readBytes())
                assertEquals("synthetic retained bytes", file.readText())
            } finally { reader.close() }
        } finally { root.deleteRecursively() }
    }
}
