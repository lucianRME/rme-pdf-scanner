package org.synapseworks.pageharbor.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Keep the decision visible without putting a fixed-height footer over the image or large text. */
@Composable
internal fun PageReviewLayout(
    preview: @Composable ColumnScope.(Dp) -> Unit,
    actions: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        val scale = LocalDensity.current.fontScale
        val spacing = Arrangement.spacedBy(8.dp)
        val imageSpace = (maxHeight - 28.dp - 34.dp * scale).coerceAtLeast(132.dp)
        val frame = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        when {
            maxWidth >= 680.dp && maxWidth > maxHeight -> {
                Row(Modifier.widthIn(max = 1080.dp).fillMaxSize().then(frame),
                    horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(Modifier.weight(1.5f).verticalScroll(rememberScrollState()), spacing) { preview(imageSpace) }
                    Column(
                        Modifier.weight(1f).align(Alignment.CenterVertically).verticalScroll(rememberScrollState()),
                        spacing, content = actions,
                    )
                }
            }
            maxHeight < 420.dp || scale >= 1.5f && maxHeight < 560.dp -> {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).then(frame), spacing) {
                    preview(imageSpace)
                    actions()
                }
            }
            else -> {
                Column(Modifier.widthIn(max = 640.dp).fillMaxSize().then(frame), spacing) {
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), spacing) { preview((imageSpace - 188.dp).coerceAtLeast(148.dp)) }
                    Column(Modifier.fillMaxWidth().heightIn(max = this@BoxWithConstraints.maxHeight * .55f).verticalScroll(rememberScrollState()),
                        spacing, content = actions)
                }
            }
        }
    }
}
