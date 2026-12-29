package com.manglish.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manglish.app.ui.theme.TuiTheme
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private val HairShape = RoundedCornerShape(2.dp)

/**
 * Draws a faint hairline coordinate grid directly behind content at zero composable cost.
 */
fun Modifier.matrixGridBackground(
    gridColor: Color,
    cellDp: Dp = 24.dp
): Modifier = drawBehind {
    val step = cellDp.toPx()
    if (step <= 0f) return@drawBehind
    val stroke = 0.6.dp.toPx()
    var x = 0f
    while (x <= size.width) {
        drawLine(
            color = gridColor,
            start = Offset(x, 0f),
            end = Offset(x, size.height),
            strokeWidth = stroke
        )
        x += step
    }
    var y = 0f
    while (y <= size.height) {
        drawLine(
            color = gridColor,
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = stroke
        )
        y += step
    }
}

/**
 * Open L-shaped corner reticles framing a hero or input canvas — no closed box border.
 */
@Composable
fun ReticleViewport(
    modifier: Modifier = Modifier,
    captionLines: List<String> = emptyList(),
    showCornerGlyphs: Boolean = false,
    showMiniWave: Boolean = false,
    borderColor: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val p = TuiTheme.palette
    val strokeColor = borderColor ?: p.borderStrong
    val baseMod = modifier
        .fillMaxWidth()
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .drawBehind {
            val arm = 16.dp.toPx()
            val sw = 1.dp.toPx()
            val w = size.width
            val h = size.height
            // Top-left L
            drawLine(strokeColor, Offset(0f, 0f), Offset(arm, 0f), sw)
            drawLine(strokeColor, Offset(0f, 0f), Offset(0f, arm), sw)
            // Top-right L
            drawLine(strokeColor, Offset(w - arm, 0f), Offset(w, 0f), sw)
            drawLine(strokeColor, Offset(w, 0f), Offset(w, arm), sw)
            // Bottom-left L
            drawLine(strokeColor, Offset(0f, h - arm), Offset(0f, h), sw)
            drawLine(strokeColor, Offset(0f, h), Offset(arm, h), sw)
            // Bottom-right L
            drawLine(strokeColor, Offset(w, h - arm), Offset(w, h), sw)
            drawLine(strokeColor, Offset(w - arm, h), Offset(w, h), sw)
        }
        .padding(14.dp)

    Box(modifier = baseMod) {
        if (showCornerGlyphs) {
            // Subtle top-left square marker echoing instrument viewfinder
            Canvas(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .size(16.dp)
            ) {
                drawRect(
                    color = p.inkMuted,
                    topLeft = Offset(2.dp.toPx(), 2.dp.toPx()),
                    size = Size(8.dp.toPx(), 8.dp.toPx()),
                    style = Stroke(width = 1.2.dp.toPx())
                )
                drawLine(
                    color = p.inkMuted,
                    start = Offset(6.dp.toPx(), 10.dp.toPx()),
                    end = Offset(6.dp.toPx(), 14.dp.toPx()),
                    strokeWidth = 1.2.dp.toPx()
                )
            }
            // Subtle top-right diagonal tick
            Canvas(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(16.dp)
            ) {
                drawLine(
                    color = p.inkMuted,
                    start = Offset(4.dp.toPx(), 12.dp.toPx()),
                    end = Offset(12.dp.toPx(), 4.dp.toPx()),
                    strokeWidth = 1.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }

        content()

        if (captionLines.isNotEmpty() || showMiniWave) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    captionLines.forEach { line ->
                        Text(
                            text = line,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.5.sp,
                            lineHeight = 12.sp,
                            letterSpacing = 0.6.sp,
                            color = p.inkMuted
                        )
                    }
                }
                if (showMiniWave) {
                    Canvas(modifier = Modifier.size(width = 40.dp, height = 10.dp)) {
                        val bars = 12
                        val gap = 1.5.dp.toPx()
                        val bw = (size.width - gap * (bars - 1)) / bars
                        for (i in 0 until bars) {
                            val norm = sin((i.toFloat() / (bars - 1)) * PI).toFloat()
                            val bh = (size.height * (0.25f + 0.75f * norm)).coerceAtLeast(2f)
                            drawRect(
                                color = p.ink,
                                topLeft = Offset(i * (bw + gap), size.height - bh),
                                size = Size(bw, bh)
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class MatrixCellGeometry(
    val row: Int,
    val col: Int,
    val r: Float,
    val angle: Float,
    val isOuterRing: Boolean,
    val coreBoost: Float,
    val radialFade: Float
)

private val PRECOMPUTED_MATRIX_CELLS: List<MatrixCellGeometry> by lazy {
    val grid = 15
    val center = (grid - 1) / 2f
    val maxR = center + 0.3f
    buildList(grid * grid) {
        for (row in 0 until grid) {
            for (col in 0 until grid) {
                val dx = col - center
                val dy = row - center
                val r = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                if (r > maxR) continue
                val angle = atan2(dy.toDouble(), dx.toDouble()).toFloat()
                add(
                    MatrixCellGeometry(
                        row = row,
                        col = col,
                        r = r,
                        angle = angle,
                        isOuterRing = r > maxR - 1.15f,
                        coreBoost = if (r < 1.6f) 0.55f else 0f,
                        radialFade = 1f - (r / (maxR + 1.4f)) * 0.35f
                    )
                )
            }
        }
    }
}

/**
 * Procedural circular dot-matrix swirling Bubble emblem rendered smoothly on Compose Canvas.
 */
@Composable
fun DotMatrixBubbleCanvas(
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    val p = TuiTheme.palette
    // Keep animation as State and read ONLY inside Canvas draw lambda to avoid 60/120fps recompositions!
    val phaseState = if (isActive) {
        val transition = rememberInfiniteTransition(label = "matrix_phase")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 8000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "phase"
        )
    } else {
        null
    }

    val outerActiveColor = remember(p.ink) { p.ink.copy(alpha = 0.80f) }
    val outerIdleColor = remember(p.inkMuted) { p.inkMuted.copy(alpha = 0.72f) }
    val idleFillColor = remember(p.ink) { p.ink.copy(alpha = 0.48f) }
    val midActiveColor = remember(p.ink) { p.ink.copy(alpha = 0.72f) }
    val lowIdleColor = remember(p.inkMuted) { p.inkMuted.copy(alpha = 0.45f) }

    Canvas(modifier = modifier) {
        val phase = phaseState?.value ?: 0f
        val grid = 15
        val side = minOf(size.width, size.height)
        val cell = side / grid
        val startX = (size.width - side) / 2f
        val startY = (size.height - side) / 2f
        val strokeStyle = Stroke(width = 1.dp.toPx())
        val outerDotSize = cell * 0.26f
        val activeBox = cell * 0.72f
        val idleBox = cell * 0.64f
        val midBox = cell * 0.68f
        val smallDot = cell * 0.24f

        for (i in PRECOMPUTED_MATRIX_CELLS.indices) {
            val c = PRECOMPUTED_MATRIX_CELLS[i]
            val cx = startX + c.col * cell + cell / 2f
            val cy = startY + c.row * cell + cell / 2f

            if (c.isOuterRing) {
                drawRect(
                    color = if (isActive) outerActiveColor else outerIdleColor,
                    topLeft = Offset(cx - outerDotSize / 2f, cy - outerDotSize / 2f),
                    size = Size(outerDotSize, outerDotSize)
                )
                continue
            }

            val spiral = cos((3f * c.angle - c.r * 0.92f - phase).toDouble()).toFloat()
            val intensity = if (isActive) {
                (spiral * 0.5f + 0.5f + c.coreBoost) * c.radialFade
            } else {
                (spiral * 0.45f + 0.52f) * (0.72f + c.coreBoost * 0.3f)
            }

            when {
                isActive && intensity > 0.78f -> {
                    drawRect(
                        color = p.ink,
                        topLeft = Offset(cx - activeBox / 2f, cy - activeBox / 2f),
                        size = Size(activeBox, activeBox)
                    )
                }
                !isActive && intensity > 0.66f -> {
                    drawRect(
                        color = idleFillColor,
                        topLeft = Offset(cx - idleBox / 2f, cy - idleBox / 2f),
                        size = Size(idleBox, idleBox)
                    )
                }
                intensity > 0.52f -> {
                    drawRect(
                        color = if (isActive) midActiveColor else outerIdleColor,
                        topLeft = Offset(cx - midBox / 2f, cy - midBox / 2f),
                        size = Size(midBox, midBox),
                        style = strokeStyle
                    )
                }
                intensity > 0.30f -> {
                    drawRect(
                        color = if (isActive) p.inkMuted else lowIdleColor,
                        topLeft = Offset(cx - smallDot / 2f, cy - smallDot / 2f),
                        size = Size(smallDot, smallDot)
                    )
                }
            }
        }
    }
}

/**
 * Signature unboxed tabular row with dynamically drawn dotted leader (never wraps or overflows).
 */
@Composable
fun DottedLeaderRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color? = null,
    subtitle: String? = null,
    showChevron: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val p = TuiTheme.palette
    val resolvedValueColor = valueColor ?: p.ink
    val rowMod = modifier
        .fillMaxWidth()
        .defaultMinSize(minHeight = 48.dp)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(vertical = 8.dp)

    Column(modifier = rowMod, verticalArrangement = Arrangement.Center) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                letterSpacing = 0.4.sp,
                color = p.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            // Dynamic dotted leader drawn cleanly on Canvas
            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(10.dp)
                    .padding(horizontal = 8.dp)
            ) {
                val dotGap = 5.dp.toPx()
                val dotR = 1.dp.toPx()
                val cy = size.height * 0.72f
                var x = dotGap * 0.5f
                while (x < size.width - dotGap * 0.3f) {
                    drawCircle(
                        color = p.inkSubtle,
                        radius = dotR,
                        center = Offset(x, cy)
                    )
                    x += dotGap
                }
            }
            Text(
                text = if (showChevron) "$value ›" else value,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                letterSpacing = 0.3.sp,
                color = resolvedValueColor,
                maxLines = 1,
                softWrap = false
            )
        }
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                color = p.inkMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun DottedLeaderToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null
) {
    val p = TuiTheme.palette
    DottedLeaderRow(
        label = label,
        value = if (checked) "ON" else "OFF",
        valueColor = if (checked) p.ok else p.inkMuted,
        subtitle = subtitle,
        onClick = { onCheckedChange(!checked) },
        modifier = modifier
    )
}

/**
 * Iconic vertical-cell segmented meter bar echoing the reference bottom scale.
 */
@Composable
fun SegmentedMeterBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    cellCount: Int = 28,
    heightDp: Dp = 18.dp,
    activeColor: Color? = null,
    inactiveColor: Color? = null
) {
    val p = TuiTheme.palette
    val clamped = fraction.coerceIn(0f, 1f)
    val fillCol = activeColor ?: p.ink
    val emptyCol = inactiveColor ?: p.inkSubtle

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(heightDp)
    ) {
        val count = cellCount.coerceAtLeast(4)
        val gap = 2.dp.toPx()
        val cw = ((size.width - gap * (count - 1)) / count).coerceAtLeast(1f)
        val filledCount = (clamped * count).toInt()
        for (i in 0 until count) {
            val left = i * (cw + gap)
            if (i < filledCount) {
                drawRect(
                    color = fillCol,
                    topLeft = Offset(left, 0f),
                    size = Size(cw, size.height)
                )
            } else {
                drawRect(
                    color = emptyCol.copy(alpha = 0.25f),
                    topLeft = Offset(left, 0f),
                    size = Size(cw, size.height)
                )
                drawRect(
                    color = emptyCol,
                    topLeft = Offset(left, 0f),
                    size = Size(cw, size.height),
                    style = Stroke(width = 0.8.dp.toPx())
                )
            }
        }
    }
}

/**
 * Interactive drag/tap segmented meter slider (no Material thumb clutter; commits on release).
 */
@Composable
fun SegmentedSliderControl(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueLabel: String,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
    cellCount: Int = 24
) {
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.001f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)

    Column(modifier = modifier.fillMaxWidth()) {
        DottedLeaderRow(
            label = label,
            value = valueLabel
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .pointerInput(valueRange) {
                    detectTapGestures { offset ->
                        val f = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        currentOnChange(valueRange.start + f * span)
                        currentOnFinished()
                    }
                }
                .pointerInput(valueRange) {
                    detectHorizontalDragGestures(
                        onDragEnd = { currentOnFinished() },
                        onDragCancel = { currentOnFinished() }
                    ) { change, _ ->
                        change.consume()
                        val f = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        currentOnChange(valueRange.start + f * span)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            SegmentedMeterBar(
                fraction = fraction,
                cellCount = cellCount,
                heightDp = 18.dp
            )
        }
    }
}

@Composable
fun <T> MatrixSegmentedChoice(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = TuiTheme.palette
    Row(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, p.borderStrong, HairShape)
            .background(p.surface, HairShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(HairShape)
                    .background(if (isSelected) p.accent else Color.Transparent)
                    .clickable { onSelect(value) }
                    .padding(horizontal = 6.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 11.5.sp,
                    letterSpacing = 0.5.sp,
                    color = if (isSelected) p.onAccent else p.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun MatrixActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    danger: Boolean = false,
    enabled: Boolean = true
) {
    val p = TuiTheme.palette
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.98f else 1f,
        animationSpec = tween(durationMillis = 100),
        label = "matrix_btn_scale"
    )

    val bg = when {
        !enabled -> p.surface
        danger -> p.err
        primary -> p.accent
        else -> Color.Transparent
    }
    val fg = when {
        !enabled -> p.inkMuted
        danger -> p.onAccent
        primary -> p.onAccent
        else -> p.ink
    }
    val stroke = when {
        !enabled -> p.border
        danger -> p.err
        primary -> p.accent
        else -> p.borderStrong
    }

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(HairShape)
            .background(bg)
            .border(1.dp, stroke, HairShape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            letterSpacing = 0.8.sp,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun MatrixSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    onTrailingClick: (() -> Unit)? = null
) {
    val p = TuiTheme.palette
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = text,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 10.5.sp,
                letterSpacing = 1.4.sp,
                color = p.inkMuted
            )
            if (!trailing.isNullOrBlank()) {
                Text(
                    text = trailing,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.5.sp,
                    letterSpacing = 0.6.sp,
                    color = p.ink,
                    modifier = if (onTrailingClick != null) {
                        Modifier
                            .clickable(onClick = onTrailingClick)
                            .padding(vertical = 4.dp, horizontal = 4.dp)
                    } else Modifier
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        HorizontalDivider(thickness = 1.dp, color = p.border)
    }
}

@Composable
fun MatrixSubScreenHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: String? = null
) {
    val p = TuiTheme.palette
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clickable(onClick = onBack)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = "‹ BACK",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    letterSpacing = 0.5.sp,
                    color = p.inkMuted
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = title,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                letterSpacing = 0.8.sp,
                color = p.ink,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!trailing.isNullOrBlank()) {
                Text(
                    text = trailing,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = p.inkMuted,
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
        }
        HorizontalDivider(thickness = 1.dp, color = p.border)
    }
}

/**
 * Tiny 6dp status dot used beside top-bar state text.
 */
@Composable
fun StatusDot(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(6.dp)) {
        drawRoundRect(
            color = color,
            cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
        )
    }
}
