package org.synapseworks.pageharbor.ui.home

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import org.synapseworks.pageharbor.R
import org.synapseworks.pageharbor.ui.theme.RmeTextButton

@Composable
internal fun CameraPermissionSettings() {
    val context = LocalContext.current
    RmeTextButton(onClick = {
        val uri = Uri.fromParts("package", context.packageName, null)
        try {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri))
        } catch (_: ActivityNotFoundException) {
            // Some managed devices do not expose application settings.
        }
    }) { Text(stringResource(R.string.camera_app_settings)) }
}
