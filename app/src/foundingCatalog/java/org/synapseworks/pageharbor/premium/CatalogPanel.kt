package org.synapseworks.pageharbor.premium

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.synapseworks.pageharbor.ui.theme.*

// Only compiled into builds that explicitly include Play catalog review.
internal interface CatalogPanel : PremiumCatalogHost {
    @Composable
    override fun CatalogAction() {
        var open by remember { mutableStateOf(false) }
        RmeSecondaryButton(onClick = { open = true }) { Text("Check Play prices") }
        if (!open) return
        val app = LocalContext.current.applicationContext
        var request by remember { mutableIntStateOf(0) }
        var result by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(request) { result = PlayStoreReader(app).checkPrices() }
        RmeModalBottomSheet(onDismissRequest = { open = false }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Google Play prices", style = MaterialTheme.typography.titleLarge)
                Text(result ?: "Looking up prices…")
                Text(if (app is LicenseTestHost) "Price check only. Review purchases under Founding premium."
                    else "Store preview only. Purchases are off.")
                if (result != null) RmeTextButton(onClick = { result = null; request++ }) { Text("Check again") }
                RmeTextButton(onClick = { open = false }) { Text("Done") }
            }
        }
    }
}
