package org.synapseworks.pageharbor.support

import android.content.ClipboardManager
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.synapseworks.pageharbor.donations.R
import org.synapseworks.pageharbor.ui.theme.PageHarborTheme

class DonationChooserTest {
    @get:Rule val compose = createComposeRule()

    @Test fun rowsAreSingleActionsAndFailedLinkCanBeCopied() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val opened = mutableListOf<String>()
        compose.setContent {
            PageHarborTheme {
                DonationChooser(onDismiss = {}, openLink = { url ->
                    opened.add(url)
                    url != DonationProvider.PayPal.url
                })
            }
        }
        for (provider in DonationProvider.entries) {
            compose.onNodeWithText(context.getString(provider.label)).performScrollTo()
                .assertHasClickAction().assertHeightIsAtLeast(48.dp).performClick()
        }
        compose.onNodeWithText(context.getString(R.string.donate_no_browser)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.donation_copy)).performClick()
        compose.waitForIdle()
        assertEquals(DonationProvider.entries.map { it.url }, opened)
        compose.runOnIdle {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            assertEquals(DonationProvider.PayPal.url, clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        }
        compose.onNodeWithText(context.getString(R.string.donation_website))
            .performScrollTo().assertIsDisplayed().assertIsEnabled().performClick()
        compose.waitForIdle()
        assertEquals(donationPage(context.resources.configuration.locales[0]), opened.last())
        assertEquals(4, opened.size)
    }
}
