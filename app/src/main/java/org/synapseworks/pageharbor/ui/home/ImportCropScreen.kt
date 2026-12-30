package org.synapseworks.pageharbor.ui.home

import org.synapseworks.pageharbor.privacy.R as PrivacyR
import org.synapseworks.pageharbor.ui.theme.RmeFilterChip
import org.synapseworks.pageharbor.ui.theme.RmePrimaryButton
import org.synapseworks.pageharbor.ui.theme.RmeSecondaryButton
import org.synapseworks.pageharbor.ui.theme.RmeTextButton

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.magnifier
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.synapseworks.pageharbor.document.booklayout.BookPreviewImage
import org.synapseworks.pageharbor.document.crop.ImportCropViewModel
import org.synapseworks.pageharbor.document.crop.PageCrop
import org.synapseworks.pageharbor.document.session.DocumentPageRotation
import org.synapseworks.pageharbor.image.DocumentFilter
import org.synapseworks.pageharbor.image.ManualImageAdjustments
import kotlin.math.roundToInt

@Composable
internal fun ImportCropScreen(model: ImportCropViewModel, onApply: () -> Unit) {
    val review = model.state ?: return
    var showOriginal by remember { mutableStateOf(false) }
    val adjusting = model.adjustment != null
    val corners = model.adjustment ?: review.crop
    val source = review.source
    BackHandler {
        if (adjusting) {
            model.adjustment = null
        } else {
            model.close()
        }
    }

    Surface(modifier = Modifier.fillMaxSize().testTag("import-crop")) {
        PageReviewLayout(
            preview = {
                if (!adjusting) {
                    Text(stringResource(PrivacyR.string.import_crop_title), modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleLarge)
                }
                if (review.busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(
                        stringResource(if (source == null) PrivacyR.string.import_crop_finding else PrivacyR.string.import_crop_preparing),
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                if (review.failed) {
                    Text(stringResource(PrivacyR.string.import_crop_failed), color = MaterialTheme.colorScheme.error)
                }
                if (source != null && !review.busy) {
                    val originalVisible = adjusting || showOriginal || review.preview == null
                    val image = if (originalVisible) source.original else requireNotNull(review.preview)
                    Text(
                        stringResource(when {
                            adjusting -> PrivacyR.string.import_crop_drag
                            originalVisible -> PrivacyR.string.import_crop_original
                            else -> PrivacyR.string.import_crop_proposal
                        }),
                        modifier = if (adjusting) Modifier.semantics { heading() } else Modifier,
                        style = if (adjusting) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
                    )
                    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        CropImage(
                            image = image,
                            maxImageHeight = maxHeight,
                            pageId = review.page.id.value,
                            filter = if (originalVisible) review.page.filter else review.filter,
                            adjustments = review.page.adjustments,
                            corners = model.adjustment,
                            onMove = { index, dx, dy ->
                                model.adjustment = model.adjustment?.moveHandle(index, dx, dy)
                            },
                        )
                    }
                }
            },
            actions = {
                if (source != null && !review.busy && !adjusting) {
                    if (review.preview != null) {
                        RmeSecondaryButton(
                            onClick = { showOriginal = !showOriginal },
                            modifier = Modifier.fillMaxWidth().testTag("import-crop-compare"),
                        ) {
                            Text(stringResource(if (showOriginal) PrivacyR.string.import_crop_show else PrivacyR.string.import_crop_compare))
                        }
                    }
                    if (review.preview != null && review.page.filter == DocumentFilter.ORIGINAL) {
                        RmeFilterChip(
                            selected = review.enhance,
                            onClick = model::toggleEnhancement,
                            label = { Text(stringResource(PrivacyR.string.import_crop_enhance)) },
                        )
                    }
                }
                if (adjusting) {
                    RmePrimaryButton(
                        onClick = {
                            model.updateCorners(corners)
                            showOriginal = false
                            model.adjustment = null
                        },
                        modifier = Modifier.fillMaxWidth().testTag("import-crop-preview-adjusted"),
                    ) { Text(stringResource(PrivacyR.string.import_crop_preview)) }
                    RmeTextButton(
                        onClick = { model.adjustment = source?.proposal ?: PageCrop.FULL },
                        modifier = Modifier.fillMaxWidth().testTag("import-crop-reset"),
                    ) {
                        Text(stringResource(if (source?.proposal == null) PrivacyR.string.import_crop_reset else PrivacyR.string.import_crop_auto))
                    }
                } else if (review.preview != null && !showOriginal) {
                    RmePrimaryButton(
                        onClick = onApply,
                        enabled = review.canApply,
                        modifier = Modifier.fillMaxWidth().testTag("import-crop-use"),
                    ) { Text(stringResource(PrivacyR.string.import_crop_use)) }
                }
                if (!adjusting && source != null && !review.busy) {
                    val adjust = { model.adjustment = review.crop }
                    val modifier = Modifier.fillMaxWidth().testTag("import-crop-adjust")
                    if (review.preview == null || showOriginal) {
                        RmePrimaryButton(onClick = adjust, modifier = modifier) {
                            Text(stringResource(PrivacyR.string.import_crop_adjust))
                        }
                    } else {
                        RmeSecondaryButton(onClick = adjust, modifier = modifier) {
                            Text(stringResource(PrivacyR.string.import_crop_adjust))
                        }
                    }
                }
                RmeTextButton(
                    onClick = model::close,
                    modifier = Modifier.fillMaxWidth().testTag("import-crop-keep"),
                ) { Text(stringResource(PrivacyR.string.import_crop_keep)) }
            },
        )
    }
}

@Composable
internal fun CropImage(
    image: BookPreviewImage,
    pageId: Long,
    filter: DocumentFilter,
    adjustments: ManualImageAdjustments,
    corners: PageCrop?,
    onMove: (Int, Float, Float) -> Unit,
    cornerTag: String = "import-crop",
    maxImageHeight: Dp,
) {
    val aspect = requireNotNull(image.metadata.width).toFloat() / requireNotNull(image.metadata.height)
    BoxWithConstraints(
        Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        val margin = if (corners == null) 0.dp else 12.dp
        val width = minOf((maxWidth - margin * 2).coerceAtLeast(1.dp), (maxImageHeight - margin * 2).coerceAtLeast(1.dp) * aspect)
        val height = width / aspect
        val uri = Uri.fromFile(image.file)
        Box(Modifier.size(width + margin * 2, height + margin * 2)) {
            FilteredDocumentPreview(
                request = FilteredPreviewRequest(
                    pageId = pageId,
                    sourceKey = uri.toString(),
                    imageMetadata = image.metadata,
                    filter = filter,
                    rotation = DocumentPageRotation.DEGREES_0,
                    adjustments = adjustments,
                ),
                pageUri = uri,
                pageNumber = 1,
                pageCount = 1,
                modifier = Modifier.align(Alignment.Center).size(width, height),
                fullBleed = true,
                fixedFrame = corners != null,
                minHeight = height,
                maxHeight = height,
            )
            if (corners != null) {
                CropControls(corners, cornerTag, width, height, margin, onMove)
            }
        }
    }
}

@Composable
private fun CropControls(
    crop: PageCrop, tag: String, width: Dp, height: Dp, margin: Dp,
    onMove: (Int, Float, Float) -> Unit,
) {
    val density = LocalDensity.current
    val w = with(density) { width.roundToPx().coerceAtLeast(1) }
    val h = with(density) { height.roundToPx().coerceAtLeast(1) }
    val inset = with(density) { margin.roundToPx() }
    val target = with(density) { 48.dp.roundToPx() }
    val points = remember(crop, w, h, inset) {
        val vertices = crop.corners.map { Offset(inset + it.x * w, inset + it.y * h) }
        vertices + vertices.mapIndexed { i, a -> (a + vertices[(i + 1) % 4]) / 2f }
    }
    val latest by rememberUpdatedState(points)
    val move by rememberUpdatedState(onMove)
    var active by remember { mutableStateOf<Int?>(null) }
    var focused by remember { mutableStateOf<Int?>(null) }
    val accent = MaterialTheme.colorScheme.primary
    val outline = Color(0xFF52F1D2)
    // Keep input in a stationary frame, even when the selected point moves under a finger.
    Box(
        Modifier.fillMaxSize()
            .pointerInput(w, h, target) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    // Match each 48 dp focus box even at the outermost image boundary.
                    // Where targets overlap prefer the nearest visible grip.
                    val nearest = latest.indices.filter { i ->
                        val point = latest[i]
                        val x = targetStart(point.x, w, inset, target)
                        val y = targetStart(point.y, h, inset, target)
                        down.position.x in x.toFloat()..(x + target).toFloat() &&
                            down.position.y in y.toFloat()..(y + target).toFloat()
                    }.minByOrNull { (latest[it] - down.position).getDistanceSquared() } ?: return@awaitEachGesture
                    down.consume()
                    active = nearest
                    try {
                        drag(down.id) { change ->
                            val delta = change.positionChange()
                            change.consume()
                            move(nearest, delta.x / w, delta.y / h)
                        }
                    } finally {
                        active = null
                    }
                }
            }
            .magnifier(sourceCenter = { active?.let { points[it] } ?: Offset.Unspecified }),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            repeat(4) { i ->
                val end = points[(i + 1) % 4]
                drawLine(Color.Black.copy(alpha = .8f), points[i], end, 3.dp.toPx())
                drawLine(outline, points[i], end, 1.5.dp.toPx())
            }
            points.forEachIndexed { i, center ->
                val selected = (active ?: focused) == i
                if (selected) drawCircle(outline.copy(alpha = .42f), 21.dp.toPx(), center)
                val color = if (selected) outline else Color.White
                if (i < 4) {
                    drawCircle(Color.Black, 10.dp.toPx(), center)
                    drawCircle(color, 9.dp.toPx(), center)
                    drawCircle(accent, 6.dp.toPx(), center)
                } else {
                    val long = 28.dp.toPx()
                    val short = 9.dp.toPx()
                    val size = if (i % 2 == 0) Size(long, short) else Size(short, long)
                    val at = center - Offset(size.width / 2, size.height / 2)
                    drawRoundRect(color, at, size, CornerRadius(short))
                    drawRoundRect(Color.Black, at, size, CornerRadius(short), style = Stroke(1.5.dp.toPx()))
                }
            }
        }
        val names = listOf(
            PrivacyR.string.import_crop_top_left, PrivacyR.string.import_crop_top_right,
            PrivacyR.string.import_crop_bottom_right, PrivacyR.string.import_crop_bottom_left,
            PrivacyR.string.import_crop_top, PrivacyR.string.import_crop_right,
            PrivacyR.string.import_crop_bottom, PrivacyR.string.import_crop_left,
        )
        val left = stringResource(PrivacyR.string.import_crop_move_left)
        val right = stringResource(PrivacyR.string.import_crop_move_right)
        val up = stringResource(PrivacyR.string.import_crop_move_up)
        val down = stringResource(PrivacyR.string.import_crop_move_down)
        points.forEachIndexed { index, point ->
            val name = stringResource(names[index])
            val position = stringResource(
                PrivacyR.string.import_crop_position, ((point.x - inset) * 100 / w).roundToInt(),
                ((point.y - inset) * 100 / h).roundToInt(),
            )
            val horizontal = index != 4 && index != 6
            val vertical = index != 5 && index != 7
            val actions = buildList {
                if (horizontal) {
                    add(CustomAccessibilityAction(left) { move(index, -.01f, 0f); true })
                    add(CustomAccessibilityAction(right) { move(index, .01f, 0f); true })
                }
                if (vertical) {
                    add(CustomAccessibilityAction(up) { move(index, 0f, -.01f); true })
                    add(CustomAccessibilityAction(down) { move(index, 0f, .01f); true })
                }
            }
            Box(
                Modifier.absoluteOffset {
                    IntOffset(
                        targetStart(point.x, w, inset, target),
                        targetStart(point.y, h, inset, target),
                    )
                }.size(48.dp)
                    .testTag(if (index < 4) "$tag-corner-$index" else "$tag-edge-${index - 4}")
                    .onFocusChanged { if (it.isFocused) focused = index else if (focused == index) focused = null }
                    .onKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                        when {
                            horizontal && event.key == Key.DirectionLeft -> move(index, -.01f, 0f)
                            horizontal && event.key == Key.DirectionRight -> move(index, .01f, 0f)
                            vertical && event.key == Key.DirectionUp -> move(index, 0f, -.01f)
                            vertical && event.key == Key.DirectionDown -> move(index, 0f, .01f)
                            else -> return@onKeyEvent false
                        }
                        true
                    }
                    .semantics {
                        contentDescription = name
                        stateDescription = position
                        customActions = actions
                    }.focusable(),
            )
        }
    }
}

private fun targetStart(point: Float, dimension: Int, inset: Int, size: Int) =
    (point.roundToInt() - size / 2).coerceIn(0, (dimension + 2 * inset - size).coerceAtLeast(0))
