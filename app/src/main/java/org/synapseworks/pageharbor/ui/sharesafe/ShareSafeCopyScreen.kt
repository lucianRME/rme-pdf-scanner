package org.synapseworks.pageharbor.ui.sharesafe

import org.synapseworks.pageharbor.privacy.R as PrivacyR
import org.synapseworks.pageharbor.ui.theme.RmeIconButton
import org.synapseworks.pageharbor.ui.theme.RmeTextButton
import org.synapseworks.pageharbor.ui.theme.RmeTextField

import android.content.ContentResolver
import android.graphics.Bitmap
import org.synapseworks.pageharbor.image.renderDisplayBitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.KeyboardType
import androidx.core.graphics.createBitmap
import androidx.exifinterface.media.ExifInterface
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import org.synapseworks.pageharbor.R
import org.synapseworks.pageharbor.document.transform
import org.synapseworks.pageharbor.document.sharesafe.SearchPage
import org.synapseworks.pageharbor.document.sharesafe.ShareSafeCopyWorkflowViewModel
import org.synapseworks.pageharbor.document.redaction.RedactionBounds
import org.synapseworks.pageharbor.document.redaction.RedactionCoordinateMapper
import org.synapseworks.pageharbor.document.redaction.RedactionRegion
import org.synapseworks.pageharbor.document.redaction.RedactionRegionId
import org.synapseworks.pageharbor.document.session.DocumentPageRotation
import org.synapseworks.pageharbor.document.sharesafe.ShareSafeConfigureStep
import org.synapseworks.pageharbor.document.sharesafe.ShareSafeCopyWorkflowState
import org.synapseworks.pageharbor.document.sharesafe.ShareSafeFailure
import org.synapseworks.pageharbor.document.sharesafe.ShareSafeDateValidator
import org.synapseworks.pageharbor.document.sharesafe.ShareSafePipelineStage
import org.synapseworks.pageharbor.document.sharesafe.ShareSafePreparedPdf
import org.synapseworks.pageharbor.document.sharesafe.ShareSafePurposeValidation
import org.synapseworks.pageharbor.document.sharesafe.ShareSafePurposeError
import org.synapseworks.pageharbor.document.sharesafe.ShareSafePurposeValidator
import org.synapseworks.pageharbor.document.sharesafe.ShareSafeRecipe
import org.synapseworks.pageharbor.document.sharesafe.ShareSafeSaveStatus
import org.synapseworks.pageharbor.document.sharesafe.ShareSafeSourceKind
import org.synapseworks.pageharbor.document.sharesafe.ShareSafeWatermarkConfig
import org.synapseworks.pageharbor.document.sharesafe.ShareSafeWatermarkGeometry
import org.synapseworks.pageharbor.document.sharesafe.ShareSafeWatermarkOpacity
import org.synapseworks.pageharbor.document.sharesafe.ShareSafeWatermarkPlacement
import org.synapseworks.pageharbor.document.targetsize.TargetSizeBytes
import org.synapseworks.pageharbor.document.targetsize.TargetSizeCustomLimitParser
import org.synapseworks.pageharbor.document.targetsize.TargetSizeCustomUnit
import org.synapseworks.pageharbor.document.targetsize.TargetSizeCustomValidation
import org.synapseworks.pageharbor.document.targetsize.formatDecimalBytes
import org.synapseworks.pageharbor.document.targetsize.formatTargetSize
import org.synapseworks.pageharbor.ui.home.ManagedDocumentPreviewState
import org.synapseworks.pageharbor.ui.home.ZoomableDocumentPreview
import org.synapseworks.pageharbor.ui.home.rememberManagedDocumentPreview
import org.synapseworks.pageharbor.ui.theme.PageHarborLayout
import org.synapseworks.pageharbor.ui.theme.RmeSecondaryButton
import org.synapseworks.pageharbor.ui.theme.RmePrimaryButton
import org.synapseworks.pageharbor.ui.theme.RmeTonalChoice
import org.synapseworks.pageharbor.ui.theme.rmeColors
import org.synapseworks.pageharbor.ui.theme.PageHarborSpacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareSafeCopyScreen(
    state: ShareSafeCopyWorkflowState,
    onBack: () -> Unit,
    onRecipe: (ShareSafeRecipe) -> Unit,
    onPage: (Int) -> Unit,
    onAddRedaction: () -> Unit,
    onSelectRedaction: (RedactionRegionId) -> Unit,
    onUpdateRedaction: (RedactionBounds) -> Unit,
    onDeleteRedaction: () -> Unit,
    onWatermarkEnabled: (Boolean) -> Unit,
    onPurpose: (String) -> Unit,
    onDateEnabled: (Boolean) -> Unit,
    onDate: (String) -> Unit,
    onPlacement: (ShareSafeWatermarkPlacement) -> Unit,
    onOpacity: (ShareSafeWatermarkOpacity) -> Unit,
    onTargetEnabled: (Boolean) -> Unit,
    onTargetBytes: (Long) -> Unit,
    onNext: () -> Unit,
    onPrepare: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onRetry: () -> Unit,
    searchWorkflow: ShareSafeCopyWorkflowViewModel? = null,
) {
    val search = searchWorkflow?.search
    val launchSearch: (() -> Unit)? = searchWorkflow?.let { { it.startSearch() } }
    BackHandler(onBack = onBack)
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        stringResource(if (search == null) R.string.share_safe_title else R.string.search_redact),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        modifier = Modifier.semantics { heading() },
                    )
                },
                navigationIcon = {
                    RmeIconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            stringResource(if (search == null) R.string.share_safe_close else R.string.redact_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Box(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            when (state) {
                ShareSafeCopyWorkflowState.Hidden,
                ShareSafeCopyWorkflowState.CardCopyHandoff,
                -> Unit
                is ShareSafeCopyWorkflowState.ChooseRecipe -> RecipeContent(state, onRecipe, launchSearch)
                is ShareSafeCopyWorkflowState.Configure -> if (search != null) {
                    // Edit and confirmation have different scroll/IME lifecycles and child trees.
                    androidx.compose.runtime.key(search.reviewing) {
                        SearchRedactionContent(search, state.targetSize.enabled, onTargetEnabled, onPrepare)
                    }
                } else ConfigureContent(
                    launchSearch = launchSearch,
                    state = state,
                    onPage = onPage,
                    onAddRedaction = onAddRedaction,
                    onSelectRedaction = onSelectRedaction,
                    onUpdateRedaction = onUpdateRedaction,
                    onDeleteRedaction = onDeleteRedaction,
                    onWatermarkEnabled = onWatermarkEnabled,
                    onPurpose = onPurpose,
                    onDateEnabled = onDateEnabled,
                    onDate = onDate,
                    onPlacement = onPlacement,
                    onOpacity = onOpacity,
                    onTargetEnabled = onTargetEnabled,
                    onTargetBytes = onTargetBytes,
                    onNext = onNext,
                    onPrepare = onPrepare,
                )
                is ShareSafeCopyWorkflowState.Preparing -> PreparingContent(state.stage)
                is ShareSafeCopyWorkflowState.Prepared -> PreparedContent(
                    state,
                    onSave,
                    onShare,
                    onBack,
                )
                is ShareSafeCopyWorkflowState.Failed -> FailedContent(state, onRetry)
            }
        }
    }
}

@Composable
private fun RecipeContent(
    state: ShareSafeCopyWorkflowState.ChooseRecipe,
    onRecipe: (ShareSafeRecipe) -> Unit,
    launchSearch: (() -> Unit)?,
) {
    Column(
        Modifier.widthIn(max = PageHarborLayout.homeContentMaxWidth).fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(PageHarborLayout.compactScreenHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(PageHarborSpacing.medium),
    ) {
        Text(stringResource(R.string.share_safe_description), style = MaterialTheme.typography.bodyLarge)
        Text(
            stringResource(R.string.share_safe_choose_recipe),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        if (state.documentAvailable && launchSearch != null) {
            RecipeCard(R.string.search_redact, R.string.search_redact_description, true, launchSearch)
        }
        RecipeCard(
            R.string.share_safe_portal,
            R.string.share_safe_portal_description,
            state.documentAvailable,
        ) { onRecipe(ShareSafeRecipe.UPLOAD_TO_PORTAL) }
        RecipeCard(R.string.share_safe_id, R.string.share_safe_id_description, true) {
            onRecipe(ShareSafeRecipe.SHARE_ID_COPY)
        }
        RecipeCard(
            R.string.share_safe_email,
            R.string.share_safe_email_description,
            state.documentAvailable,
        ) { onRecipe(ShareSafeRecipe.EMAIL_DOCUMENT) }
        RecipeCard(
            R.string.share_safe_archive,
            R.string.share_safe_archive_description,
            state.documentAvailable,
        ) { onRecipe(ShareSafeRecipe.ARCHIVE_DOCUMENT) }
        if (!state.documentAvailable) {
            Text(
                stringResource(R.string.share_safe_tool_unavailable),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RecipeCard(title: Int, description: Int, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        onClick = onClick,
        color = MaterialTheme.rmeColors.surfaceLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            Modifier.padding(horizontal = PageHarborSpacing.large, vertical = PageHarborSpacing.medium),
            horizontalArrangement = Arrangement.spacedBy(PageHarborSpacing.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(PageHarborSpacing.extraSmall),
            ) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = MaterialTheme.rmeColors.iconSecondary,
            )
        }
    }
}

@Composable
private fun ConfigureContent(
    state: ShareSafeCopyWorkflowState.Configure,
    launchSearch: (() -> Unit)?,
    onPage: (Int) -> Unit,
    onAddRedaction: () -> Unit,
    onSelectRedaction: (RedactionRegionId) -> Unit,
    onUpdateRedaction: (RedactionBounds) -> Unit,
    onDeleteRedaction: () -> Unit,
    onWatermarkEnabled: (Boolean) -> Unit,
    onPurpose: (String) -> Unit,
    onDateEnabled: (Boolean) -> Unit,
    onDate: (String) -> Unit,
    onPlacement: (ShareSafeWatermarkPlacement) -> Unit,
    onOpacity: (ShareSafeWatermarkOpacity) -> Unit,
    onTargetEnabled: (Boolean) -> Unit,
    onTargetBytes: (Long) -> Unit,
    onNext: () -> Unit,
    onPrepare: () -> Unit,
) {
    val presetBytes = listOf(
        TargetSizeBytes.KB_200,
        TargetSizeBytes.KB_500,
        TargetSizeBytes.MB_1,
        TargetSizeBytes.MB_2,
    )
    var customSelected by rememberSaveable(state.recipe) {
        mutableStateOf(state.targetSize.maximumBytes !in presetBytes)
    }
    var customText by rememberSaveable(state.recipe) { mutableStateOf("") }
    var customUnit by rememberSaveable(state.recipe) { mutableStateOf(TargetSizeCustomUnit.MB) }
    val customValidation = TargetSizeCustomLimitParser.parse(customText, customUnit)
    val primaryEnabled = when (state.step) {
        ShareSafeConfigureStep.PURPOSE -> state.watermark.isValid
        ShareSafeConfigureStep.SIZE -> !state.targetSize.enabled || !customSelected ||
            customValidation is TargetSizeCustomValidation.Valid
        else -> true
    }
    Column(
        Modifier
            .widthIn(max = PageHarborLayout.homeContentMaxWidth)
            .fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(PageHarborLayout.compactScreenHorizontalPadding),
            verticalArrangement = Arrangement.spacedBy(PageHarborSpacing.medium),
        ) {
            if (state.step == ShareSafeConfigureStep.REDACT && launchSearch != null) {
                RmeSecondaryButton(launchSearch, Modifier.fillMaxWidth()) { Text(stringResource(R.string.search_redact)) }
            }
            when (state.step) {
                ShareSafeConfigureStep.REDACT -> RedactionStep(
                    state,
                    onPage,
                    onAddRedaction,
                    onSelectRedaction,
                    onUpdateRedaction,
                    onDeleteRedaction,
                )
                ShareSafeConfigureStep.PURPOSE -> PurposeStep(
                    state = state,
                    onEnabled = onWatermarkEnabled,
                    onPurpose = onPurpose,
                    onDateEnabled = onDateEnabled,
                    onDate = onDate,
                    onPlacement = onPlacement,
                    onOpacity = onOpacity,
                )
                ShareSafeConfigureStep.SIZE -> SizeStep(
                    state = state,
                    presetBytes = presetBytes,
                    customSelected = customSelected,
                    customText = customText,
                    customUnit = customUnit,
                    customValidation = customValidation,
                    onEnabled = onTargetEnabled,
                    onBytes = onTargetBytes,
                    onCustomSelected = { customSelected = it },
                    onCustomText = { customText = it },
                    onCustomUnit = { customUnit = it },
                )
                ShareSafeConfigureStep.REVIEW -> ReviewStep(state)
            }
        }
        ShareSafeStickyActionRegion {
            RmePrimaryButton(
                onClick = if (state.step == ShareSafeConfigureStep.REVIEW) onPrepare else onNext,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                enabled = primaryEnabled,
            ) {
                Text(
                    stringResource(
                        if (state.step == ShareSafeConfigureStep.REVIEW) {
                            R.string.share_safe_prepare
                        } else {
                            R.string.share_safe_next
                        },
                    ),
                )
            }
        }
    }
}

@Composable
private fun RedactionStep(
    state: ShareSafeCopyWorkflowState.Configure,
    onPage: (Int) -> Unit,
    onAdd: () -> Unit,
    onSelect: (RedactionRegionId) -> Unit,
    onUpdate: (RedactionBounds) -> Unit,
    onDelete: () -> Unit,
) {
    Text(
        stringResource(R.string.share_safe_redact_heading),
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.semantics { heading() },
    )
    Text(stringResource(R.string.share_safe_redact_description))
    RmePrimaryButton(onClick = onAdd, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Icon(Icons.Default.Add, null)
        Text(stringResource(R.string.share_safe_add_redaction))
    }
    state.selectedPagePreviewUri?.let { uri ->
        RedactionPagePreview(
            uri = uri,
            rotation = state.selectedPageRotation,
            redactions = state.redactions,
            selected = state.selectedRedactionId,
            onSelect = onSelect,
            onUpdate = onUpdate,
        )
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RmeIconButton(enabled = state.selectedPageIndex > 0, onClick = {
            onPage(state.selectedPageIndex - 1)
        }) {
            Icon(
                Icons.AutoMirrored.Filled.NavigateBefore,
                stringResource(R.string.share_safe_previous_page),
            )
        }
        Text(stringResource(R.string.share_safe_page_indicator, state.selectedPageIndex + 1, state.pageCount))
        RmeIconButton(enabled = state.selectedPageIndex < state.pageCount - 1, onClick = {
            onPage(state.selectedPageIndex + 1)
        }) {
            Icon(
                Icons.AutoMirrored.Filled.NavigateNext,
                stringResource(R.string.share_safe_next_page),
            )
        }
    }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(PageHarborSpacing.small),
    ) {
        state.redactions.forEachIndexed { index, region ->
            RmeTonalChoice(
                selected = region.id == state.selectedRedactionId,
                onClick = { onSelect(region.id) },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("${index + 1}") }
        }
    }
    val selected = state.redactions.firstOrNull { it.id == state.selectedRedactionId }
    if (selected != null) {
        RedactionAdjustmentControls(selected.bounds, state.selectedPageRotation, onUpdate)
        RmeSecondaryButton(
            onClick = onDelete,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Icon(Icons.Default.Delete, null)
            Text(stringResource(R.string.share_safe_delete_redaction))
        }
    }
}

@Composable
internal fun RedactionAdjustmentControls(
    bounds: RedactionBounds,
    rotation: DocumentPageRotation,
    onUpdate: (RedactionBounds) -> Unit,
) {
    val movements = listOf(
        "←" to (-0.025f to 0f),
        "↑" to (0f to -0.025f),
        "↓" to (0f to 0.025f),
        "→" to (0.025f to 0f),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        movements.forEachIndexed { index, (label, delta) ->
            val description = stringResource(listOf(R.string.redact_left, R.string.redact_up,
                R.string.redact_down, R.string.redact_right)[index])
            RmeSecondaryButton(
                onClick = {
                    moveRedactionInDisplaySpace(
                        sourceBounds = bounds,
                        rotation = rotation,
                        deltaX = delta.first,
                        deltaY = delta.second,
                    )?.let(onUpdate)
                },
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            ) { Text(label, Modifier.clearAndSetSemantics { contentDescription = description }) }
        }
    }
    val shrink = stringResource(R.string.redact_shrink)
    val grow = stringResource(R.string.redact_grow)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        RmeSecondaryButton(
            onClick = {
                resizeRedactionInDisplaySpace(bounds, rotation, -0.025f)?.let(onUpdate)
            },
            modifier = Modifier.heightIn(min = 48.dp),
        ) { Text("−", Modifier.clearAndSetSemantics { contentDescription = shrink }) }
        RmeSecondaryButton(
            onClick = {
                resizeRedactionInDisplaySpace(bounds, rotation, 0.025f)?.let(onUpdate)
            },
            modifier = Modifier.heightIn(min = 48.dp),
        ) { Text("+", Modifier.clearAndSetSemantics { contentDescription = grow }) }
    }
}

@Composable
internal fun RedactionPagePreview(
    uri: Uri?,
    rotation: DocumentPageRotation,
    redactions: List<RedactionRegion>,
    selected: RedactionRegionId?,
    onSelect: (RedactionRegionId) -> Unit,
    onUpdate: (RedactionBounds) -> Unit,
    page: SearchPage? = null,
    highlights: List<RedactionBounds> = emptyList(),
    readOnly: Boolean = false,
    onReady: (Boolean) -> Unit = {},
) {
    val resolver = LocalContext.current.contentResolver
    val preview by rememberManagedDocumentPreview(
        requestKey = page ?: (uri to rotation),
        decode = {
            if (page != null) page.preview()
            else decodeBoundedRedactionPreview(resolver, requireNotNull(uri), rotation)
        },
    )
    androidx.compose.runtime.LaunchedEffect(preview) {
        onReady(preview is ManagedDocumentPreviewState.Ready)
    }
    val minimumTargetPx = with(LocalDensity.current) { 48.dp.toPx() }
    val selectedOutlineColor = MaterialTheme.colorScheme.primary
    Surface(
        Modifier.fillMaxWidth().heightIn(min = if (page == null) 260.dp else 140.dp, max = 520.dp),
        color = MaterialTheme.rmeColors.previewBackground,
        shape = MaterialTheme.shapes.large,
    ) {
        Box(contentAlignment = Alignment.Center) {
            when (val current = preview) {
                ManagedDocumentPreviewState.Loading -> CircularProgressIndicator()
                ManagedDocumentPreviewState.Unavailable -> Text(
                    stringResource(R.string.scan_preview_unavailable),
                )
                is ManagedDocumentPreviewState.Ready -> ZoomableDocumentPreview(
                    bitmap = current.owner.bitmap.asImageBitmap(),
                    resetKey = page ?: (uri to rotation),
                    description = stringResource(if (readOnly) R.string.redact_preview else R.string.share_safe_redaction_preview),
                    modifier = Modifier.aspectRatio(
                        current.owner.bitmap.width.toFloat() / current.owner.bitmap.height,
                    ),
                ) {
                    Canvas(
                        Modifier.fillMaxSize().shareSafeRedactionDragGestures(
                            previewKey = page ?: uri,
                            imageWidthPx = current.owner.bitmap.width,
                            imageHeightPx = current.owner.bitmap.height,
                            rotation = rotation,
                            regions = if (readOnly) emptyList() else redactions,
                            selectedId = selected,
                            minimumTargetPx = minimumTargetPx,
                            onSelect = onSelect,
                            onUpdate = onUpdate,
                        ),
                    ) {
                        val geometry = redactionPreviewGeometry(
                            viewportWidthPx = size.width,
                            viewportHeightPx = size.height,
                            imageWidthPx = current.owner.bitmap.width,
                            imageHeightPx = current.owner.bitmap.height,
                        )
                        fun coverage(bounds: RedactionBounds): RedactionBounds {
                            val rotated = RedactionCoordinateMapper.rotate(bounds, rotation)
                            if (page == null) return rotated
                            return RedactionCoordinateMapper.coveredNormalizedBounds(rotated, page.width, page.height)
                                ?: rotated
                        }
                        highlights.forEach { bounds ->
                            val box = coverage(bounds)
                            val origin = Offset(
                                geometry.leftPx + box.left * geometry.widthPx,
                                geometry.topPx + box.top * geometry.heightPx,
                            )
                            val extent = Size(box.width * geometry.widthPx, box.height * geometry.heightPx)
                            drawRect(androidx.compose.ui.graphics.Color(0x70FFCA28), origin, extent)
                            drawRect(androidx.compose.ui.graphics.Color(0xFFBD5300), origin, extent, style = Stroke(2.dp.toPx()))
                        }
                        redactions.forEach { region ->
                            val displayBounds = coverage(region.bounds)
                            val topLeft = Offset(
                                geometry.leftPx + displayBounds.left * geometry.widthPx,
                                geometry.topPx + displayBounds.top * geometry.heightPx,
                            )
                            val regionSize = Size(
                                displayBounds.width * geometry.widthPx,
                                displayBounds.height * geometry.heightPx,
                            )
                            drawRect(
                                color = androidx.compose.ui.graphics.Color.Black,
                                topLeft = topLeft,
                                size = regionSize,
                            )
                            if (region.id == selected) {
                                drawRect(
                                    color = selectedOutlineColor,
                                    topLeft = topLeft,
                                    size = regionSize,
                                    style = Stroke(width = 2.dp.toPx()),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PurposeStep(
    state: ShareSafeCopyWorkflowState.Configure,
    onEnabled: (Boolean) -> Unit,
    onPurpose: (String) -> Unit,
    onDateEnabled: (Boolean) -> Unit,
    onDate: (String) -> Unit,
    onPlacement: (ShareSafeWatermarkPlacement) -> Unit,
    onOpacity: (ShareSafeWatermarkOpacity) -> Unit,
) {
    val config = state.watermark
    Text(
        stringResource(R.string.share_safe_purpose_heading),
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.semantics { heading() },
    )
    ToggleRow(stringResource(R.string.share_safe_watermark_toggle), config.enabled, onEnabled)
    if (!config.enabled) return
    val validation = ShareSafePurposeValidator.validate(config.purposeText)
    RmeTextField(
        value = config.purposeText,
        onValueChange = onPurpose,
        label = { Text(stringResource(R.string.share_safe_purpose_label)) },
        supportingText = {
            Text(
                if (validation is ShareSafePurposeValidation.Invalid && config.purposeText.isNotEmpty()) {
                    stringResource(
                        when (validation.reason) {
                            ShareSafePurposeError.EMPTY -> R.string.share_safe_purpose_empty
                            ShareSafePurposeError.TOO_LONG -> R.string.share_safe_purpose_too_long
                            ShareSafePurposeError.TOO_MANY_LINES -> R.string.share_safe_purpose_too_many_lines
                            ShareSafePurposeError.CONTROL_CHARACTER -> R.string.share_safe_purpose_invalid_character
                        },
                    )
                } else {
                    stringResource(R.string.share_safe_purpose_support)
                },
            )
        },
        isError = validation !is ShareSafePurposeValidation.Valid && config.purposeText.isNotEmpty(),
        modifier = Modifier.fillMaxWidth(),
        minLines = 1,
        maxLines = 3,
    )
    ToggleRow(stringResource(R.string.share_safe_date_toggle), config.includeDate, onDateEnabled)
    if (config.includeDate) {
        RmeTextField(
            value = config.dateText,
            onValueChange = onDate,
            label = { Text(stringResource(R.string.share_safe_date_label)) },
            supportingText = {
                Text(stringResource(
                    if (ShareSafeDateValidator.isValid(config.dateText)) {
                        R.string.share_safe_date_support
                    } else {
                        R.string.share_safe_date_invalid
                    },
                ))
            },
            isError = !ShareSafeDateValidator.isValid(config.dateText),
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
    }
    ChoiceRow(
        stringResource(R.string.share_safe_placement),
        ShareSafeWatermarkPlacement.entries,
        config.placement,
        onPlacement,
    ) { placementLabel(it) }
    ChoiceRow(
        stringResource(R.string.share_safe_opacity),
        ShareSafeWatermarkOpacity.entries,
        config.opacity,
        onOpacity,
    ) { opacityLabel(it) }
    if (config.renderedText != null) {
        WatermarkPreview(state.selectedPagePreviewUri, config)
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SizeStep(
    state: ShareSafeCopyWorkflowState.Configure,
    presetBytes: List<Long>,
    customSelected: Boolean,
    customText: String,
    customUnit: TargetSizeCustomUnit,
    customValidation: TargetSizeCustomValidation,
    onEnabled: (Boolean) -> Unit,
    onBytes: (Long) -> Unit,
    onCustomSelected: (Boolean) -> Unit,
    onCustomText: (String) -> Unit,
    onCustomUnit: (TargetSizeCustomUnit) -> Unit,
) {
    Text(
        stringResource(R.string.share_safe_size_heading),
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.semantics { heading() },
    )
    ToggleRow(stringResource(R.string.share_safe_size_toggle), state.targetSize.enabled, onEnabled)
    Text(stringResource(R.string.share_safe_size_support), color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (state.targetSize.enabled) {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(PageHarborSpacing.small),
            verticalArrangement = Arrangement.spacedBy(PageHarborSpacing.extraSmall),
        ) {
            presetBytes.forEach { bytes ->
                RmeTonalChoice(
                    selected = !customSelected && state.targetSize.maximumBytes == bytes,
                    onClick = { onCustomSelected(false); onBytes(bytes) },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(formatTargetSize(bytes)) }
            }
            RmeTonalChoice(
                selected = customSelected,
                onClick = { onCustomSelected(true) },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.fit_limit_custom)) }
        }
        if (customSelected) {
            RmeTextField(
                value = customText,
                onValueChange = { value ->
                    onCustomText(value)
                    (TargetSizeCustomLimitParser.parse(value, customUnit)
                        as? TargetSizeCustomValidation.Valid)?.let { onBytes(it.bytes) }
                },
                label = { Text(stringResource(R.string.fit_limit_custom_value)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = customText.isNotEmpty() &&
                    customValidation !is TargetSizeCustomValidation.Valid,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(PageHarborSpacing.small),
            ) {
                TargetSizeCustomUnit.entries.forEach { unit ->
                    RmeTonalChoice(
                        selected = unit == customUnit,
                        onClick = {
                            onCustomUnit(unit)
                            (TargetSizeCustomLimitParser.parse(customText, unit)
                                as? TargetSizeCustomValidation.Valid)?.let { onBytes(it.bytes) }
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text(unit.name) }
                }
            }
        }
    }
}

@Composable
private fun ReviewStep(state: ShareSafeCopyWorkflowState.Configure) {
    Text(
        stringResource(R.string.share_safe_review_heading),
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.semantics { heading() },
    )
    Text(state.title, style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.share_safe_redaction_summary, state.redactions.size))
    Text(
        state.watermark.renderedText ?: stringResource(R.string.share_safe_no_watermark),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        if (state.targetSize.enabled) formatTargetSize(state.targetSize.maximumBytes)
        else stringResource(R.string.share_safe_no_size_limit),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun PreparingContent(stage: ShareSafePipelineStage) {
    val message = when (stage) {
        ShareSafePipelineStage.SANITIZING -> R.string.share_safe_preparing_sanitizing
        ShareSafePipelineStage.WATERMARKING -> R.string.share_safe_preparing_watermarking
        ShareSafePipelineStage.COMPRESSING -> R.string.share_safe_preparing_compressing
        ShareSafePipelineStage.FINAL_VERIFYING -> R.string.share_safe_preparing_verifying
    }
    Column(
        Modifier.padding(PageHarborSpacing.extraLarge).semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(PageHarborSpacing.medium),
    ) {
        CircularProgressIndicator()
        Text(stringResource(message), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun PreparedContent(
    state: ShareSafeCopyWorkflowState.Prepared,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onChange: () -> Unit,
) {
    val saving = state.saveStatus == ShareSafeSaveStatus.Saving
    Column(
        Modifier.widthIn(max = PageHarborLayout.homeContentMaxWidth).fillMaxSize(),
    ) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(PageHarborLayout.compactScreenHorizontalPadding),
            verticalArrangement = Arrangement.spacedBy(PageHarborSpacing.medium),
        ) {
            FinalPdfPreview(state.prepared)
            Text(stringResource(R.string.share_safe_ready), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(
                R.string.share_safe_result_size,
                formatDecimalBytes(state.prepared.bytes),
                state.prepared.pageCount,
            ))
            when (val save = state.saveStatus) {
                ShareSafeSaveStatus.Idle, ShareSafeSaveStatus.ChoosingDestination -> Unit
                ShareSafeSaveStatus.Saving -> Text(stringResource(R.string.share_safe_saving))
                is ShareSafeSaveStatus.Saved -> ShareSafeNotice(
                    stringResource(R.string.share_safe_saved, formatDecimalBytes(save.bytes)),
                    ShareSafeNoticeTone.SUCCESS,
                )
                is ShareSafeSaveStatus.Failed -> ShareSafeNotice(
                    stringResource(R.string.share_safe_failed),
                    ShareSafeNoticeTone.ERROR,
                )
            }
            if (state.shareFailed) {
                ShareSafeNotice(
                    stringResource(R.string.share_safe_share_failed),
                    ShareSafeNoticeTone.ERROR,
                )
            }
        }
        ShareSafeStickyActionRegion {
            val stacked = LocalDensity.current.fontScale >= 1.8f
            if (stacked) {
                Column(verticalArrangement = Arrangement.spacedBy(PageHarborSpacing.small)) {
                    ShareSafeResultActions(onSave, onShare, saving, stacked = true)
                }
            } else {
                ShareSafeResultActions(onSave, onShare, saving, stacked = false)
            }
            RmeTextButton(
                onClick = onChange,
                enabled = !saving,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.share_safe_change_settings)) }
        }
    }
}

@Composable
private fun ShareSafeResultActions(
    onSave: () -> Unit,
    onShare: () -> Unit,
    saving: Boolean,
    stacked: Boolean,
) {
    val save: @Composable (Modifier) -> Unit = { modifier ->
        RmePrimaryButton(
            onClick = onSave,
            enabled = !saving,
            modifier = modifier.heightIn(min = 48.dp),
        ) { Icon(Icons.Default.Save, null); Text(stringResource(PrivacyR.string.document_export_pdf)) }
    }
    val share: @Composable (Modifier) -> Unit = { modifier ->
        RmeSecondaryButton(
            onClick = onShare,
            enabled = !saving,
            modifier = modifier.heightIn(min = 48.dp),
        ) { Icon(Icons.Default.Share, null); Text(stringResource(PrivacyR.string.pdf_share_action)) }
    }
    if (stacked) {
        save(Modifier.fillMaxWidth())
        share(Modifier.fillMaxWidth())
    } else {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(PageHarborSpacing.small),
        ) {
            save(Modifier.weight(1f))
            share(Modifier.weight(1f))
        }
    }
}

@Composable
internal fun ShareSafeStickyActionRegion(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp,
    ) {
        Column(
            modifier = Modifier.padding(PageHarborSpacing.medium),
            verticalArrangement = Arrangement.spacedBy(PageHarborSpacing.small),
            content = content,
        )
    }
}

@Composable
private fun FailedContent(state: ShareSafeCopyWorkflowState.Failed, onRetry: () -> Unit) {
    Column(
        Modifier.widthIn(max = PageHarborLayout.homeContentMaxWidth).fillMaxWidth()
            .padding(PageHarborLayout.compactScreenHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(PageHarborSpacing.medium),
    ) {
        Text(
            stringResource(
                when (state.reason) {
                    ShareSafeFailure.PROCESS_INTERRUPTED -> R.string.share_safe_interrupted
                    ShareSafeFailure.TARGET_NOT_REACHABLE -> R.string.share_safe_target_not_reachable
                    else -> R.string.share_safe_failed
                },
            ),
            style = MaterialTheme.typography.titleMedium,
        )
        if (state.canRetry) RmePrimaryButton(
            onClick = onRetry,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(stringResource(
                if (state.reason == ShareSafeFailure.TARGET_NOT_REACHABLE) {
                    R.string.share_safe_change_target
                } else {
                    R.string.share_safe_retry
                },
            ))
        }
    }
}

@Composable
private fun <T> ChoiceRow(
    title: String,
    values: List<T>,
    selected: T,
    onSelected: (T) -> Unit,
    label: @Composable (T) -> String,
) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    val choices: @Composable () -> Unit = {
        values.forEach { value ->
            RmeTonalChoice(
                selected = value == selected,
                onClick = { onSelected(value) },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(label(value)) }
        }
    }
    if (LocalDensity.current.fontScale >= 1.8f) {
        Column(verticalArrangement = Arrangement.spacedBy(PageHarborSpacing.small)) {
            choices()
        }
    } else {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(PageHarborSpacing.small),
        ) {
            choices()
        }
    }
}

@Composable
internal fun ToggleRow(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}

@Composable
private fun ShareSafeNotice(text: String, tone: ShareSafeNoticeTone) {
    val contentColor = when (tone) {
        ShareSafeNoticeTone.SUCCESS -> MaterialTheme.rmeColors.success
        ShareSafeNoticeTone.ERROR -> MaterialTheme.colorScheme.error
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.rmeColors.surfaceMedium,
        contentColor = contentColor,
        shape = MaterialTheme.shapes.medium,
    ) {
        Text(text, Modifier.padding(PageHarborSpacing.small))
    }
}

private enum class ShareSafeNoticeTone {
    SUCCESS,
    ERROR,
}

@Composable
private fun WatermarkPreview(uri: Uri?, config: ShareSafeWatermarkConfig) {
    val text = config.renderedText ?: return
    val description = stringResource(R.string.share_safe_watermark_preview)
    val resolver = LocalContext.current.contentResolver
    val preview by rememberManagedDocumentPreview(
        requestKey = uri,
        decode = { uri?.let { decodeBoundedPreview(resolver, it) } },
    )
    Surface(
        Modifier.fillMaxWidth().heightIn(min = 260.dp, max = 420.dp)
            .semantics { contentDescription = description },
        color = MaterialTheme.rmeColors.previewBackground,
        shape = MaterialTheme.shapes.large,
    ) {
        Box(contentAlignment = Alignment.Center) {
            when (val current = preview) {
                ManagedDocumentPreviewState.Loading -> CircularProgressIndicator()
                ManagedDocumentPreviewState.Unavailable -> Text(
                    stringResource(R.string.scan_preview_unavailable),
                )
                is ManagedDocumentPreviewState.Ready -> ZoomableDocumentPreview(
                    bitmap = current.owner.bitmap.asImageBitmap(),
                    resetKey = uri to config,
                    description = description,
                    exposeDescription = false,
                    modifier = Modifier.aspectRatio(
                        current.owner.bitmap.width.toFloat() / current.owner.bitmap.height,
                    ),
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val lines = text.lines()
                        ShareSafeWatermarkGeometry.stamps(config.placement).forEach { stamp ->
                            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = Color.BLACK
                                alpha = config.opacity.alpha
                                textAlign = Paint.Align.CENTER
                                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                                textSize = minOf(size.width, size.height) * stamp.textSizeFraction
                            }
                            val maximumWidth = size.width * stamp.maximumWidthFraction
                            val widest = lines.maxOf(paint::measureText).coerceAtLeast(1f)
                            if (widest > maximumWidth) paint.textSize *= maximumWidth / widest
                            val metrics = paint.fontMetrics
                            val lineHeight = (metrics.descent - metrics.ascent) * 1.08f
                            val firstBaseline = size.height * stamp.centerY -
                                lineHeight * lines.size / 2f - metrics.ascent
                            withTransform({
                                rotate(
                                    stamp.rotationDegrees,
                                    Offset(size.width * stamp.centerX, size.height * stamp.centerY),
                                )
                            }) {
                                lines.forEachIndexed { index, line ->
                                    drawContext.canvas.nativeCanvas.drawText(
                                        line,
                                        size.width * stamp.centerX,
                                        firstBaseline + index * lineHeight,
                                        paint,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FinalPdfPreview(prepared: ShareSafePreparedPdf) {
    var pageIndex by rememberSaveable(prepared.sha256) { mutableIntStateOf(0) }
    LaunchedEffect(prepared.pageCount) { pageIndex = pageIndex.coerceIn(0, prepared.pageCount - 1) }
    val preview by rememberManagedDocumentPreview(
        requestKey = prepared.sha256 to pageIndex,
        decode = { renderPdfPage(prepared.artifact.file, pageIndex) },
    )
    val description = stringResource(
        R.string.share_safe_preview_description,
        pageIndex + 1,
        prepared.pageCount,
    )
    Column(verticalArrangement = Arrangement.spacedBy(PageHarborSpacing.small)) {
        Surface(
            Modifier.fillMaxWidth().heightIn(min = 320.dp, max = 560.dp)
                .semantics { contentDescription = description },
            color = MaterialTheme.rmeColors.previewBackground,
            shape = MaterialTheme.shapes.large,
        ) {
            Box(contentAlignment = Alignment.Center) {
                when (val current = preview) {
                    ManagedDocumentPreviewState.Loading -> Text(
                        stringResource(R.string.share_safe_preview_loading),
                    )
                    ManagedDocumentPreviewState.Unavailable -> Text(
                        stringResource(R.string.share_safe_preview_unavailable),
                    )
                    is ManagedDocumentPreviewState.Ready -> ZoomableDocumentPreview(
                        bitmap = current.owner.bitmap.asImageBitmap(),
                        resetKey = prepared.sha256 to pageIndex,
                        description = description,
                        exposeDescription = false,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RmeIconButton(enabled = pageIndex > 0, onClick = { pageIndex-- }) {
                Icon(Icons.AutoMirrored.Filled.NavigateBefore, stringResource(R.string.share_safe_previous_page))
            }
            Text(stringResource(R.string.share_safe_page_indicator, pageIndex + 1, prepared.pageCount))
            RmeIconButton(enabled = pageIndex < prepared.pageCount - 1, onClick = { pageIndex++ }) {
                Icon(Icons.AutoMirrored.Filled.NavigateNext, stringResource(R.string.share_safe_next_page))
            }
        }
    }
}

@Composable
private fun placementLabel(value: ShareSafeWatermarkPlacement): String = stringResource(
    when (value) {
        ShareSafeWatermarkPlacement.DIAGONAL -> R.string.share_safe_placement_diagonal
        ShareSafeWatermarkPlacement.FOOTER -> R.string.share_safe_placement_footer
        ShareSafeWatermarkPlacement.REPEATED -> R.string.share_safe_placement_repeated
    },
)

@Composable
private fun opacityLabel(value: ShareSafeWatermarkOpacity): String = stringResource(
    when (value) {
        ShareSafeWatermarkOpacity.LIGHT -> R.string.share_safe_opacity_light
        ShareSafeWatermarkOpacity.NORMAL -> R.string.share_safe_opacity_normal
        ShareSafeWatermarkOpacity.STRONG -> R.string.share_safe_opacity_strong
    },
)

internal fun decodeBoundedRedactionPreview(
    contentResolver: ContentResolver,
    uri: Uri,
    rotation: DocumentPageRotation,
): Bitmap? {
    val decoded = decodeBoundedPreview(contentResolver, uri) ?: return null
    return try {
        transform(decoded, ExifInterface.ORIENTATION_NORMAL, rotation).also { transformed ->
            if (transformed !== decoded) decoded.recycle()
        }
    } catch (_: Exception) {
        decoded.recycle()
        null
    } catch (_: OutOfMemoryError) {
        decoded.recycle()
        null
    }
}

internal fun decodeBoundedPreview(
    contentResolver: ContentResolver,
    uri: Uri,
): Bitmap? = try {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { decoder, info, _ ->
            var sample = 1
            while (max(info.size.width / sample, info.size.height / sample) > 1_400) sample *= 2
            decoder.setTargetSampleSize(sample)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } else {
        decodeBoundedLegacy(contentResolver, uri)
    }
} catch (_: Exception) {
    null
} catch (_: OutOfMemoryError) {
    null
}

private fun decodeBoundedLegacy(contentResolver: ContentResolver, uri: Uri): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (max(bounds.outWidth / sample, bounds.outHeight / sample) > 1_400) sample *= 2
    return contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}

private fun renderPdfPage(file: File, pageIndex: Int): Bitmap? = try {
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
        PdfRenderer(descriptor).use { renderer ->
            if (pageIndex !in 0 until renderer.pageCount) return null
            renderer.openPage(pageIndex).use { page ->
                val scale = minOf(1_600f / max(page.width, page.height), 1f)
                renderDisplayBitmap(
                    (page.width * scale).roundToInt().coerceAtLeast(1),
                    (page.height * scale).roundToInt().coerceAtLeast(1),
                ) { bitmap ->
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
        }
    }
} catch (_: Exception) {
    null
} catch (_: OutOfMemoryError) {
    null
}
