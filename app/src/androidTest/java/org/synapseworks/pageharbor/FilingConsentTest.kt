package org.synapseworks.pageharbor

import org.synapseworks.pageharbor.privacy.R as PrivacyR
import android.app.Activity
import android.content.Intent
import android.provider.DocumentsContract
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.app.ActivityOptionsCompat
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.synapseworks.pageharbor.ui.home.AutomaticFilingDialog

@SdkSuppress(minSdkVersion = 29)
class FilingConsentTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val open = mutableStateOf(true)
    private val screens = mutableListOf<String>()
    private var result: String? = "Download/Synthetic"
    private val registry = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, contract.createIntent(context, input).action)
                val tree = result?.let { DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", "primary:$it") }
                dispatchResult(requestCode, if (tree == null) Activity.RESULT_CANCELED else Activity.RESULT_OK, Intent().setData(tree))
            }
        }
    }

    @Before fun start() {
        check(context.packageName.endsWith(".phase2test"))
        check(ScanSyncCopies.folder(context) == null)
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registry) {
                MaterialTheme {
                    if (open.value) AutomaticFilingDialog({ open.value = false }, { error("Unexpected scan") }, screens::add)
                }
            }
        }
    }

    @After fun finish() {
        if (context.packageName.endsWith(".phase2test")) ScanSyncCopies.disable(context)
    }

    private fun text(id: Int) = compose.onNodeWithText(context.getString(id))
    private fun tap(id: Int) {
        text(id).performScrollTo().assertIsDisplayed().performClick()
        compose.waitForIdle()
    }

    @Test fun cancelInvalidFolderDismissAndReopenDoNotActivate() {
        text(PrivacyR.string.filing_off).assertExists()
        text(PrivacyR.string.filing_enable).assertDoesNotExist()
        result = null
        tap(PrivacyR.string.filing_choose)
        assertNull(ScanSyncCopies.folder(context))
        result = "Download"
        tap(PrivacyR.string.filing_choose)
        text(PrivacyR.string.sync_scan_copy_destination).assertExists()
        text(PrivacyR.string.filing_enable).assertDoesNotExist()
        result = "Download/Synthetic"
        tap(PrivacyR.string.filing_choose)
        text(PrivacyR.string.filing_enable).assertExists()
        text(PrivacyR.string.filing_close).performClick()
        compose.waitForIdle()
        compose.runOnIdle { open.value = true }
        text(PrivacyR.string.filing_off).assertExists()
        text(PrivacyR.string.filing_enable).assertDoesNotExist()
        assertNull(ScanSyncCopies.folder(context))
        assertTrue(screens.isEmpty())
    }

    private fun enable() {
        tap(PrivacyR.string.filing_choose)
        assertNull(ScanSyncCopies.folder(context))
        compose.onNodeWithText(context.getString(PrivacyR.string.filing_path, "Download/Synthetic/")).assertExists()
        listOf(PrivacyR.string.filing_scope, PrivacyR.string.filing_risk, PrivacyR.string.filing_retention, PrivacyR.string.filing_prior,
            PrivacyR.string.filing_separate).forEach { text(it).assertExists() }
        tap(PrivacyR.string.filing_enable)
        assertEquals("Download/Synthetic/", ScanSyncCopies.folder(context))
        assertNull(ScanSyncCopies.linkedFolder(context))
        assertTrue(screens.isEmpty())
    }

    @Test fun explicitPhoneConsentAndStopAreIndependentOfSync() {
        enable()
        text(PrivacyR.string.filing_on).assertExists()
        tap(PrivacyR.string.filing_disable)
        assertNull(ScanSyncCopies.folder(context))
        assertNull(ScanSyncCopies.linkedFolder(context))
        text(PrivacyR.string.filing_off).assertExists()
        assertTrue(screens.isEmpty())
    }

    @Test fun onlyVerifiedCompanionCanBeLinkedAndUnlinkKeepsPhoneCopies() {
        enable()
        if (!SyncCompanion.trusted(context)) {
            text(PrivacyR.string.filing_link).assertDoesNotExist()
            text(PrivacyR.string.filing_install_phone).assertExists()
            assertFalse(ScanSyncCopies.linkAfterConsent(context, "Download/Synthetic/"))
            assertNull(ScanSyncCopies.linkedFolder(context))
            return
        }
        tap(PrivacyR.string.filing_link)
        assertEquals(listOf("filing"), screens)
        assertEquals("Download/Synthetic/", ScanSyncCopies.linkedFolder(context))
        tap(PrivacyR.string.filing_unlink)
        assertNull(ScanSyncCopies.linkedFolder(context))
        assertEquals("Download/Synthetic/", ScanSyncCopies.folder(context))
        tap(PrivacyR.string.filing_link)
        tap(PrivacyR.string.filing_disable)
        assertNull(ScanSyncCopies.linkedFolder(context))
        assertNull(ScanSyncCopies.folder(context))
    }
}
