package org.synapseworks.pageharbor

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.synapseworks.pageharbor.document.capture.CaptureMode
import org.synapseworks.pageharbor.document.capture.ContinuousCaptureViewModel
import org.synapseworks.pageharbor.document.cardcopy.CardCopyWorkflowState
import org.synapseworks.pageharbor.document.session.*
import org.synapseworks.pageharbor.quickactions.QuickScan
import org.synapseworks.pageharbor.quickactions.intent
import org.synapseworks.pageharbor.quickactions.quickScan
import org.synapseworks.pageharbor.receipt.ReceiptViewModel
import org.synapseworks.pageharbor.security.*

class QuickScanActivityTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val models get() = ViewModelProvider(compose.activity)
    private val camera get() = models[ContinuousCaptureViewModel::class.java]
    private val receipt get() = models[ReceiptViewModel::class.java]
    private val queue get() = models[ProtectedActionQueueViewModel::class.java]

    private fun send(scan: QuickScan) {
        instrumentation.callActivityOnNewIntent(compose.activity, scan.intent(context))
    }

    @Test fun onlyExplicitPayloadFreeActionsCanRoute() {
        val scan = QuickScan.DOCUMENT.intent(context)
        assertEquals(QuickScan.DOCUMENT, scan.quickScan(context))
        assertEquals(0, scan.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK)
        assertNull(Intent(scan).setComponent(null).quickScan(context))
        assertNull(Intent(scan).setData(Uri.parse("content://example/page")).quickScan(context))
        assertNull(Intent(scan).setType("image/jpeg").quickScan(context))
        assertNull(Intent(scan).apply { clipData = ClipData.newPlainText("test", "test") }.quickScan(context))
        assertNull(Intent(scan).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY).quickScan(context))
        assertEquals(QuickScan.DOCUMENT, Intent(scan).putExtra("destination", "ignored").quickScan(context))
    }

    @Test fun repeatedRequestsDoNotChangeCameraOwnerOrReopenAfterCancel() {
        compose.runOnIdle {
            send(QuickScan.DOCUMENT)
            val first = requireNotNull(camera.state)
            assertEquals(CaptureMode.DOCUMENT, first.mode)
            QuickScan.entries.forEach(::send)
            assertEquals(first.owner, camera.state?.owner)
            assertNull(receipt.state)
            assertEquals(CardCopyWorkflowState.Hidden, compose.activity.cardCopyWorkflowStateForTest())
            compose.activity.cancelContinuousCapture()
        }
        compose.activityRule.scenario.recreate()
        compose.runOnIdle {
            assertNull(camera.state)
            assertNull(queue.scan)
            send(QuickScan.CARD)
            send(QuickScan.RECEIPT)
            assertTrue(compose.activity.cardCopyWorkflowStateForTest() is CardCopyWorkflowState.AcquireSides)
            assertNull(receipt.state)
            compose.activity.cardCopyWorkflowForTest().back()
        }
    }

    @Test fun existingDocumentCannotBecomeACaptureDestination() {
        val page = DocumentPage(DocumentPageId(1), DocumentResource("content://test/synthetic",
            DocumentResourceOwnership.USER_OR_EXTERNAL), DocumentSourceCategory.SCAN)
        compose.runOnIdle {
            compose.activity.installDocumentSessionForTest(DocumentSession(listOf(page)))
        }
        val session = models[PageHarborSessionViewModel::class.java]
        val original = session.documentSession
        QuickScan.entries.forEach { action ->
            compose.runOnIdle { send(action) }
            compose.onNodeWithText("Return to document").performClick()
            compose.runOnIdle {
                assertSame(original, session.documentSession)
                assertNull(camera.state)
                assertNull(receipt.state)
                assertEquals(CardCopyWorkflowState.Hidden, compose.activity.cardCopyWorkflowStateForTest())
                assertNull(queue.scan)
            }
        }
        compose.runOnIdle { session.clearScan() }
    }

    @Test fun shareWinsInEitherArrivalOrder() {
        val actions = ProtectedActionQueueViewModel()
        val share = PendingProtectedAction.InboundIntent(Intent(Intent.ACTION_SEND), "synthetic")
        val scan = PendingProtectedAction.Scan(QuickScan.RECEIPT)
        actions.enqueue(scan)
        actions.enqueue(share)
        actions.enqueue(scan)
        assertSame(share, actions.poll())
        assertNull(actions.takeScan())
        assertNull(actions.poll())
    }

    @Test fun lockedRequestSurvivesRotationAndRunsOnlyOnceAfterAuthentication() {
        compose.runOnIdle {
            val lock = models[AppLockViewModel::class.java]
            lock.setup(AutoLockTimeout.IMMEDIATELY, AppLockAuthenticationAvailability.AVAILABLE)
            lock.lockNow()
        }
        try {
            compose.runOnIdle {
                send(QuickScan.RECEIPT)
                send(QuickScan.DOCUMENT)
                assertNull(camera.state)
                assertNull(receipt.state)
            }
            compose.activityRule.scenario.recreate()
            compose.runOnIdle {
                assertEquals(QuickScan.RECEIPT, queue.scan?.target)
                assertNull(receipt.state)
                unlock()
            }
            compose.waitUntil(10_000) { receipt.state != null }
            compose.runOnIdle {
                assertNull(queue.scan)
                assertNull(camera.state)
                receipt.close()
            }
        } finally {
            compose.runOnIdle {
                unlock()
                models[AppLockViewModel::class.java].disableAfterAuthentication()
            }
        }
    }

    private fun unlock() {
        val lock = models[AppLockViewModel::class.java]
        if (lock.state.value.phase == AppLockPhase.LOCKED) {
            val request = requireNotNull(lock.beginAuthentication(AppLockAuthenticationAvailability.AVAILABLE))
            lock.onAuthenticationResult(request.id, AppLockAuthenticationResult.Success)
        }
    }
}
