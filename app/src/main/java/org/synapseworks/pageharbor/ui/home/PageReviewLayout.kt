package org.synapseworks.pageharbor.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** Measure the controls first. Only the space left over belongs to the page. */
@Composable
internal fun PageReviewLayout(
    preview: @Composable ColumnScope.() -> Unit,
    actions: @Composable ColumnScope.() -> Unit,
) {
    val spacing = Arrangement.spacedBy(6.dp)
    val scale = LocalDensity.current.fontScale
    val pane: @Composable (Modifier) -> Unit = { modifier ->
        BoxWithConstraints(modifier) {
            // Short windows can scroll the entire page pane without scrolling the actions away.
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .height(maxOf(maxHeight, 132.dp + 94.dp * scale)),
                spacing, content = preview,
            )
        }
    }
    BoxWithConstraints(
        Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (maxWidth > maxHeight && maxWidth >= 500.dp) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                pane(Modifier.weight(1f).fillMaxHeight())
                Column(
                    Modifier.width((this@BoxWithConstraints.maxWidth * .4f).coerceIn(224.dp, 392.dp))
                        .align(Alignment.CenterVertically).verticalScroll(rememberScrollState()),
                    spacing, content = actions,
                )
            }
        } else {
            Column(Modifier.fillMaxSize(), spacing) {
                pane(Modifier.weight(1f).fillMaxWidth())
                Column(
                    Modifier.align(Alignment.CenterHorizontally).widthIn(max = 600.dp).fillMaxWidth()
                        .heightIn(max = this@BoxWithConstraints.maxHeight * .52f)
                        .verticalScroll(rememberScrollState()).padding(horizontal = 6.dp),
                    spacing, content = actions,
                )
            }
        }
    }
}
