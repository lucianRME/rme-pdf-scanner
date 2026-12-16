package org.synapseworks.pageharbor.ui.sharesafe

import org.synapseworks.pageharbor.privacy.R as PrivacyR
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import org.synapseworks.pageharbor.ui.home.PrivateFindField
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import org.synapseworks.pageharbor.R
import org.synapseworks.pageharbor.document.sharesafe.RedactionSearch
import org.synapseworks.pageharbor.ui.theme.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchRedactionContent(
    editor: RedactionSearch,
    compress: Boolean,
    onCompress: (Boolean) -> Unit,
    prepare: () -> Unit,
) {
    val review = editor.reviewing
    val page = editor.pages[editor.page]
    val match = editor.current
    val selected = editor.selected
    val hits = editor.results.hits
    val progress = editor.progress
    val regions = editor.regions
    val focus = LocalFocusManager.current
    var ready by remember(page, review) { mutableStateOf(false) }
    val action: @Composable () -> Unit = {
        RmePrimaryButton(
            onClick = {
                focus.clearFocus()
                if (review) prepare() else editor.review(true)
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            enabled = editor.canPreview && ready,
        ) { Text(stringResource(if (review) R.string.redact_prepare else R.string.redact_preview)) }
    }
    Column(Modifier.widthIn(max = PageHarborLayout.readingContentMaxWidth).fillMaxSize()) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val screenHeight = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height / density.density
        val compact = screenHeight < 420 ||
            (review && (screenHeight < 600 || density.fontScale > 1.4f))
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(PageHarborLayout.compactScreenHorizontalPadding),
            verticalArrangement = Arrangement.spacedBy(PageHarborSpacing.small),
        ) {
            if (!review) {
                PrivateFindField {
                    RmeTextField(
                        value = editor.query, onValueChange = editor::edit, singleLine = true,
                        label = { Text(stringResource(R.string.redact_find)) },
                        enabled = progress == null, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(
                            autoCorrectEnabled = false, imeAction = ImeAction.Search,
                        ),
                        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    )
                }
                editor.terms.filter { it != editor.query }.forEach { term ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(term, Modifier.weight(1f))
                        RmeIconButton({ editor.removeTerm(term) }, enabled = !editor.busy) {
                            Icon(Icons.Default.Close, stringResource(R.string.redact_remove, term))
                        }
                    }
                }
                if (progress != null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(stringResource(R.string.redact_processing, minOf(editor.pages.size, progress + 1), editor.pages.size))
                    if (editor.refreshing) RmeTextButton(editor::cancelRecognition) { Text(stringResource(R.string.redact_stop)) }
                } else if (!editor.refreshed && editor.canRefresh) {
                    Text(stringResource(R.string.redact_intro), style = MaterialTheme.typography.bodyMedium)
                    RmeSecondaryButton({ focus.clearFocus(); editor.load(true) }, Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.redact_ocr))
                    }
                }
            }
            if (editor.results.truncated) {
                Text(stringResource(R.string.redact_limit), color = MaterialTheme.colorScheme.error)
            } else {
                Text(
                    if (editor.searching) stringResource(R.string.redact_searching)
                    else stringResource(R.string.redact_count, hits.size, selected.size),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (review) {
                Text(stringResource(R.string.redact_summary, editor.affected, editor.manual))
                Text(stringResource(PrivacyR.string.redact_check), style = MaterialTheme.typography.bodyMedium)
                RmeTextButton({ editor.review(false) }) { Text(stringResource(R.string.redact_edit)) }
            }
            if (!review && hits.isNotEmpty()) {
                Stepper(
                    if (match == null) stringResource(R.string.redact_no_match_here)
                    else stringResource(R.string.ocr_match_position, editor.position + 1, hits.size),
                    R.string.ocr_previous_match, R.string.ocr_next_match,
                ) { focus.clearFocus(); editor.goToMatch(it) }
                if (match != null) {
                    Text(match.snippet, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
            }
            key(page, review) {
                RedactionPagePreview(
                    null, page.source.rotation, regions, editor.active, editor::focus, editor::adjust,
                    page = page, highlights = if (review) emptyList() else match?.boxes.orEmpty(),
                    readOnly = review, onReady = { ready = it },
                )
            }
            Stepper(
                stringResource(R.string.share_safe_page_indicator, editor.page + 1, editor.pages.size),
                R.string.share_safe_previous_page, R.string.share_safe_next_page,
                editor.page > 0, editor.page < editor.pages.lastIndex,
            ) { editor.goToPage(editor.page + it) }
            if (!review && match != null) {
                if (match.boxes.isEmpty()) {
                    Text(stringResource(R.string.redact_manual))
                } else {
                    val chosen = match.occurrence in selected
                    RmeSecondaryButton({
                        if (chosen) editor.remove(match = match.occurrence) else editor.select(false)
                    }, Modifier.fillMaxWidth(), enabled = !editor.results.truncated && !editor.busy) {
                        Text(stringResource(if (chosen) R.string.redact_deselect else R.string.redact_select))
                    }
                    Text(stringResource(R.string.redact_whole), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (!review && (hits.isNotEmpty() || selected.isNotEmpty())) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RmeTextButton({ editor.select(true) }, enabled = !editor.busy &&
                        !editor.results.truncated && hits.any { it.boxes.isNotEmpty() && it.occurrence !in selected }) {
                        Text(stringResource(R.string.redact_all))
                    }
                    RmeTextButton(editor::clear, enabled = selected.isNotEmpty()) {
                        Text(stringResource(R.string.redact_clear))
                    }
                    RmeTextButton(editor::addTerm, enabled = editor.query.isNotBlank() && !editor.busy && !editor.results.truncated) {
                        Text(stringResource(R.string.redact_more))
                    }
                }
            }
            if (editor.incomplete.isNotEmpty() && progress == null) {
                Text(stringResource(R.string.redact_incomplete, pageRanges(editor.incomplete)), style = MaterialTheme.typography.bodyMedium)
            }
            val missing = hits.count { it.boxes.isEmpty() }
            if (missing == 1) Text(stringResource(R.string.redact_one_manual))
            if (missing > 1) Text(stringResource(R.string.redact_manual_count, missing))
            if (review) {
                ToggleRow(stringResource(R.string.redact_compress), compress, onCompress)
            } else {
                HorizontalDivider()
                RmeSecondaryButton(editor::addManual, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.share_safe_add_redaction))
                }
                if (regions.isNotEmpty()) {
                    val i = regions.indexOfFirst { it.id == editor.active }
                    val label = if (i < 0) stringResource(R.string.share_safe_redaction_summary, regions.size)
                    else stringResource(R.string.redact_region, i + 1, regions.size)
                    Stepper(label, R.string.redact_prev, R.string.redact_next) {
                        editor.focus(regions[Math.floorMod(if (i < 0 && it < 0) -1 else i + it, regions.size)].id)
                    }
                    if (i >= 0) {
                        if (editor.activeIsAutomatic) Text(stringResource(R.string.redact_adjust))
                        RedactionAdjustmentControls(regions[i].bounds, page.source.rotation, editor::adjust)
                        RmeTextButton({ editor.remove() }) { Text(stringResource(R.string.share_safe_delete_redaction)) }
                    }
                }
                if (editor.refreshed && editor.incomplete.isNotEmpty() && editor.canRefresh) {
                    RmeTextButton({ editor.load(true) }) { Text(stringResource(R.string.redact_ocr)) }
                }
            }
            if (compact) action()
        }
        if (!compact && !WindowInsets.isImeVisible) ShareSafeStickyActionRegion { action() }
    }
}

@Composable
private fun Stepper(
    label: String, previous: Int, next: Int, before: Boolean = true, after: Boolean = true,
    change: (Int) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        RmeIconButton({ change(-1) }, enabled = before) {
            Icon(Icons.AutoMirrored.Filled.NavigateBefore, stringResource(previous))
        }
        Text(label, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        RmeIconButton({ change(1) }, enabled = after) {
            Icon(Icons.AutoMirrored.Filled.NavigateNext, stringResource(next))
        }
    }
}

private fun pageRanges(indices: List<Int>): String = buildList {
    var from = 0
    while (from < indices.size) {
        var to = from
        while (to < indices.lastIndex && indices[to + 1] == indices[to] + 1) to++
        add(if (from == to) (indices[from] + 1).toString() else (indices[from] + 1).toString() + "–" + (indices[to] + 1))
        from = to + 1
    }
}.joinToString()

