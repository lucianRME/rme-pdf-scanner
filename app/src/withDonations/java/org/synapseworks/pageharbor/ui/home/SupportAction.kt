package org.synapseworks.pageharbor.ui.home

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import org.synapseworks.pageharbor.donations.R
import org.synapseworks.pageharbor.support.DonationChooser
import org.synapseworks.pageharbor.support.openDonationLink

@Composable
internal fun rememberSupportAction(): MoreAction? {
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf(false) }
    if (open) {
        DonationChooser(onDismiss = { open = false }, openLink = { openDonationLink(context, it) })
    }
    return MoreAction(
        Icons.Default.Favorite,
        R.string.more_donate_title,
        R.string.more_donate_description,
        { open = true },
    )
}
