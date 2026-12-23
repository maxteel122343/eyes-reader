package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate700

data class ChartSeries(
    val id: String,
    val label: String,
    val color: Color,
    val values: List<Float>,
    val enabled: Boolean = true,
)

@Composable
fun SmoothMultiLineChart(
    title: String,
    subtitle: String,
    series: List<ChartSeries>,
    onToggleSeries: (String) -> Unit,
    modifier: Modifier = Modifier,
    emptyHint: String = "Enable the camera to stream live blendshape curves.",
) {
    val activeSeries = series.filter { it.enabled }
    val hasData = series.any { it.values.size >= 2 }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f), MaterialTheme.shapes.large)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Slate400,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val sampleCount = series.maxOfOrNull { it.values.size } ?: 0
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "$sampleCount pts",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }

            // Interactive Recharts-style legend chips with 48dp touch targets.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                series.forEach { item ->
                    val latestPct = ((item.values.lastOrNull() ?: 0f) * 100f).toInt()
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (item.enabled) item.color.copy(alpha = 0.16f)
                                else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f),
                            )
                            .border(
                                width = 1.dp,
                                color = if (item.enabled) item.color.copy(alpha = 0.65f) else Slate700,
                                shape = RoundedCornerShape(50),
                            )
                            .clickable { onToggleSeries(item.id) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("chart_legend_${item.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (item.enabled) item.color else Slate400.copy(alpha = 0.5f)),
                        )
                        Text(
                            text = "${item.label} $latestPct%",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (item.enabled) MaterialTheme.colorScheme.onSurface else Slate400,
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                contentAlignment = Alignment.Center,
            ) {
                if (!hasData) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(16.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ShowChart,
                            contentDescription = "No chart data yet",
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                            modifier = Modifier.size(32.dp),
                        )
                        Text(
                            text = emptyHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = Slate400,
                        )
                    }
                } else {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
                    ) {
                        val gridColor = Color(0xFF334155).copy(alpha = 0.45f)
                        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                        val steps = 4
                        for (i in 0..steps) {
                            val y = size.height * (i.toFloat() / steps)
                            drawLine(
                                color = gridColor,
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = if (i == steps) null else dashEffect,
                            )
                        }

                        activeSeries.forEach { s ->
                            val pts = s.values
                            if (pts.size < 2) return@forEach

                            val xStep = size.width / (pts.size - 1).coerceAtLeast(1)
                            val linePath = Path()
                            val areaPath = Path()

                            val firstY = size.height * (1f - pts[0].coerceIn(0f, 1f))
                            linePath.moveTo(0f, firstY)
                            areaPath.moveTo(0f, size.height)
                            areaPath.lineTo(0f, firstY)

                            for (i in 1 until pts.size) {
                                val prevX = (i - 1) * xStep
                                val prevY = size.height * (1f - pts[i - 1].coerceIn(0f, 1f))
                                val currX = i * xStep
                                val currY = size.height * (1f - pts[i].coerceIn(0f, 1f))
                                val midX = (prevX + currX) * 0.5f
                                linePath.cubicTo(midX, prevY, midX, currY, currX, currY)
                                areaPath.cubicTo(midX, prevY, midX, currY, currX, currY)
                            }

                            val lastX = (pts.size - 1) * xStep
                            val lastY = size.height * (1f - pts.last().coerceIn(0f, 1f))
                            areaPath.lineTo(lastX, size.height)
                            areaPath.close()

                            drawPath(
                                path = areaPath,
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        s.color.copy(alpha = 0.22f),
                                        s.color.copy(alpha = 0.0f),
                                    ),
                                ),
                            )
                            drawPath(
                                path = linePath,
                                color = s.color.copy(alpha = 0.25f),
                                style = Stroke(
                                    width = 6.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                ),
                            )
                            drawPath(
                                path = linePath,
                                color = s.color,
                                style = Stroke(
                                    width = 2.2.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                ),
                            )
                            drawCircle(
                                color = s.color,
                                radius = 4.dp.toPx(),
                                center = Offset(lastX, lastY),
                            )
                            drawCircle(
                                color = Color(0xFF0B1120),
                                radius = 2.dp.toPx(),
                                center = Offset(lastX, lastY),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BidirectionalMeterRow(
    label: String,
    detail: String,
    leftValue: Float,
    rightValue: Float,
    threshold: Float,
    supported: Boolean,
    bilateralOnly: Boolean = false,
    limitationNote: String? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), MaterialTheme.shapes.small)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = if (supported) MaterialTheme.colorScheme.onSurface else Slate400,
            )
            Text(
                text = when {
                    !supported -> "UNSUPPORTED"
                    bilateralOnly -> "LIVE ${(leftValue * 100).toInt()}% (BILATERAL)"
                    else -> "L ${(leftValue * 100).toInt()}% · R ${(rightValue * 100).toInt()}%"
                },
                style = MaterialTheme.typography.labelSmall,
                color = when {
                    !supported -> MaterialTheme.colorScheme.error
                    bilateralOnly -> Slate400
                    else -> MaterialTheme.colorScheme.secondary
                },
            )
        }
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = Slate400,
        )
        if (bilateralOnly) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(leftValue.coerceIn(0f, 1f))
                        .height(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (supported) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                            else MaterialTheme.colorScheme.error.copy(alpha = 0.65f),
                        ),
                )
            }
            if (!limitationNote.isNullOrBlank()) {
                Text(
                    text = limitationNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (supported) Slate400 else MaterialTheme.colorScheme.error.copy(alpha = 0.9f),
                )
            }
        } else if (supported) {
            val activeLeft = leftValue >= threshold
            val activeRight = rightValue >= threshold
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(leftValue.coerceIn(0f, 1f))
                            .height(8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (activeLeft) MaterialTheme.colorScheme.secondary
                                else MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                            ),
                    )
                }
                Spacer(
                    modifier = Modifier
                        .width(2.dp)
                        .height(12.dp)
                        .background(MaterialTheme.colorScheme.outline),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(rightValue.coerceIn(0f, 1f))
                            .height(8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (activeRight) MaterialTheme.colorScheme.tertiary
                                else MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                            ),
                    )
                }
            }
        }
    }
}
