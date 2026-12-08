package com.chargewatch.app.ui.components

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chargewatch.app.core.format.Fmt
import java.util.Locale
import kotlin.math.abs

data class ChartSeries(
    val label: String,
    val color: Color,
    val values: List<Float?>,
    val fill: Boolean = false,
)

/** 简洁的时间序列折线图，使用原生 Canvas 绘制，无第三方依赖。 */
@Composable
fun TimeSeriesChart(
    timestamps: List<Long>,
    series: List<ChartSeries>,
    modifier: Modifier = Modifier,
    height: Dp = 180.dp,
    unit: String = "W",
    targetValue: Float? = null,
    targetLabel: String? = null,
    yMinZero: Boolean = true,
    showTimeAxis: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val density = androidx.compose.ui.platform.LocalDensity.current
    val labelPaint = remember {
        Paint().apply {
            isAntiAlias = true
            textAlign = Paint.Align.LEFT
        }
    }
    val rightPaint = remember {
        Paint().apply {
            isAntiAlias = true
            textAlign = Paint.Align.RIGHT
        }
    }
    val centerPaint = remember {
        Paint().apply {
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
        }
    }
    val axisColor = colors.onSurfaceVariant.copy(alpha = 0.55f)
    val gridColor = colors.outline.copy(alpha = 0.22f)
    val textColor = colors.onSurfaceVariant

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceVariant.copy(alpha = 0.35f)),
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(height)) {
            labelPaint.textSize = 10.sp.toPx()
            labelPaint.color = textColor.toArgb()
            rightPaint.textSize = 10.sp.toPx()
            rightPaint.color = textColor.toArgb()
            centerPaint.textSize = 12.sp.toPx()
            centerPaint.color = textColor.toArgb()

            val padLeft = 38.dp.toPx()
            val padRight = 10.dp.toPx()
            val padTop = 12.dp.toPx()
            val padBottom = if (showTimeAxis) 22.dp.toPx() else 10.dp.toPx()
            val chartW = size.width - padLeft - padRight
            val chartH = size.height - padTop - padBottom
            if (chartW <= 0f || chartH <= 0f) return@Canvas

            val validValues = series.flatMap { s -> s.values.filterNotNull() }
            if (timestamps.size < 2 || validValues.isEmpty()) {
                drawContext.canvas.nativeCanvas.drawText(
                    "正在采集数据…",
                    size.width / 2f,
                    size.height / 2f,
                    centerPaint,
                )
                return@Canvas
            }

            var minV = validValues.minOrNull() ?: 0f
            var maxV = validValues.maxOrNull() ?: 1f
            if (targetValue != null) {
                minV = minOf(minV, targetValue)
                maxV = maxOf(maxV, targetValue)
            }
            if (yMinZero) minV = 0f
            if (abs(maxV - minV) < 0.5f) {
                maxV += 1f
                if (yMinZero) minV = 0f
            }
            val span = (maxV - minV).coerceAtLeast(0.1f)
            val displayMax = maxV + span * 0.12f
            val displayMin = if (yMinZero) 0f else minV - span * 0.08f
            val displaySpan = (displayMax - displayMin).coerceAtLeast(0.1f)
            fun yOf(v: Float): Float =
                padTop + chartH - ((v - displayMin) / displaySpan * chartH).toFloat()

            val tStart = timestamps.first()
            val tEnd = timestamps.last()
            val tSpan = (tEnd - tStart).coerceAtLeast(1L)
            fun xOf(index: Int): Float {
                val t = timestamps.getOrElse(index) { tEnd }
                return padLeft + ((t - tStart).toDouble() / tSpan * chartW).toFloat()
            }

            // 横向网格与 Y 轴标签
            val gridLines = 3
            for (i in 0..gridLines) {
                val frac = i / gridLines.toFloat()
                val y = padTop + chartH * frac
                drawLine(
                    color = gridColor,
                    start = Offset(padLeft, y),
                    end = Offset(size.width - padRight, y),
                    strokeWidth = 1f,
                )
                val value = displayMax - (displayMax - displayMin) * frac
                val label = if (displaySpan >= 20f) {
                    String.format(Locale.CHINA, "%.0f", value)
                } else {
                    String.format(Locale.CHINA, "%.1f", value)
                }
                drawContext.canvas.nativeCanvas.drawText(
                    label,
                    4.dp.toPx(),
                    y + 3.5.dp.toPx(),
                    labelPaint,
                )
            }

            // 目标线
            if (targetValue != null) {
                val y = yOf(targetValue)
                drawLine(
                    color = colors.tertiary.copy(alpha = 0.65f),
                    start = Offset(padLeft, y),
                    end = Offset(size.width - padRight, y),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
                )
                if (targetLabel != null) {
                    drawContext.canvas.nativeCanvas.drawText(
                        targetLabel,
                        size.width - padRight - 2.dp.toPx(),
                        y - 4.dp.toPx(),
                        rightPaint,
                    )
                }
            }

            // 折线
            series.forEach { s ->
                if (s.values.size != timestamps.size) return@forEach
                val linePath = Path()
                var started = false
                var firstX = 0f
                var lastX = 0f
                s.values.forEachIndexed { index, value ->
                    if (value == null || !value.isFinite()) return@forEachIndexed
                    val x = xOf(index)
                    val y = yOf(value)
                    if (!started) {
                        linePath.moveTo(x, y)
                        firstX = x
                        started = true
                    } else {
                        linePath.lineTo(x, y)
                    }
                    lastX = x
                }
                if (started) {
                    if (s.fill) {
                        val fillPath = Path().apply {
                            addPath(linePath)
                            lineTo(lastX, padTop + chartH)
                            lineTo(firstX, padTop + chartH)
                            close()
                        }
                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    s.color.copy(alpha = 0.28f),
                                    s.color.copy(alpha = 0.0f),
                                ),
                                startY = padTop,
                                endY = padTop + chartH,
                            ),
                        )
                    }
                    drawPath(
                        path = linePath,
                        color = s.color,
                        style = Stroke(
                            width = 2.2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }
            }

            // X 轴时间标签
            if (showTimeAxis) {
                val labelCount = 3
                for (i in 0 until labelCount) {
                    val frac = i / (labelCount - 1).toFloat()
                    val t = tStart + ((tEnd - tStart) * frac).toLong()
                    val text = Fmt.clock(t)
                    val paint = if (i == 0) labelPaint else rightPaint
                    val x = if (i == 0) padLeft else if (i == labelCount - 1) size.width - padRight else padLeft + chartW / 2f
                    val y = size.height - 6.dp.toPx()
                    if (i == 1) {
                        val midPaint = Paint(centerPaint).apply {
                            textAlign = Paint.Align.CENTER
                            textSize = 10.sp.toPx()
                            color = textColor.toArgb()
                        }
                        drawContext.canvas.nativeCanvas.drawText(text, x, y, midPaint)
                    } else {
                        drawContext.canvas.nativeCanvas.drawText(text, x, y, paint)
                    }
                }
            }
        }
    }
}

@Composable
fun ChartLegend(series: List<ChartSeries>, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        series.forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(s.color),
                )
                Text(
                    text = s.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
    }
}

/** 电量圆环：显示当前电量与目标刻度。 */
@Composable
fun BatteryRing(
    level: Int,
    targetLevel: Int,
    modifier: Modifier = Modifier,
    size: Dp = 92.dp,
) {
    val colors = MaterialTheme.colorScheme
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxWidth().height(size)) {
            val stroke = 8.dp.toPx()
            val inset = stroke / 2f + 2.dp.toPx()
            val arcSize = androidx.compose.ui.geometry.Size(
                width = this.size.width - inset * 2,
                height = this.size.height - inset * 2,
            )
            val topLeft = Offset(inset, inset)
            drawArc(
                color = colors.surfaceVariant,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            val progress = (level / 100f).coerceIn(0f, 1f)
            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        colors.secondary,
                        colors.primary,
                        colors.primary,
                    ),
                ),
                startAngle = 135f,
                sweepAngle = 270f * progress,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            // 目标刻度
            val targetAngle = 135f + 270f * (targetLevel / 100f).coerceIn(0f, 1f)
            val rad = Math.toRadians(targetAngle.toDouble())
            val radius = (this.size.width - inset * 2) / 2f
            val cx = this.size.width / 2f
            val cy = this.size.height / 2f
            val start = Offset(
                cx + (radius - stroke * 0.9f) * kotlin.math.cos(rad).toFloat(),
                cy + (radius - stroke * 0.9f) * kotlin.math.sin(rad).toFloat(),
            )
            val end = Offset(
                cx + (radius + stroke * 0.5f) * kotlin.math.cos(rad).toFloat(),
                cy + (radius + stroke * 0.5f) * kotlin.math.sin(rad).toFloat(),
            )
            drawLine(
                color = colors.tertiary.copy(alpha = 0.9f),
                start = start,
                end = end,
                strokeWidth = 2.dp.toPx(),
            )
        }
        androidx.compose.foundation.layout.Column(
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "$level%",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
            )
            Text(
                text = "目标 $targetLevel%",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}
