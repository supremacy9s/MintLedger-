package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.CategoryBreakdownItem
import com.example.model.ChartBucket
import com.example.model.CumulativeSpendPoint
import com.example.model.DayOfWeekBucket
import com.example.model.PaymentSourceBreakdownItem
import com.example.model.TimeOfDayBucket
import com.example.ui.theme.TabularAmountSmall
import com.example.ui.theme.TabularAmountTitle
import com.example.util.Formatters

@Composable
fun InteractiveSpendBarChart(
    buckets: List<ChartBucket>,
    selectedIndex: Int?,
    onSelectIndex: (Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val maxAmount = (buckets.maxOfOrNull { it.amount } ?: 0.0).coerceAtLeast(1.0)
    val primaryColor = MaterialTheme.colorScheme.primary
    val mutedColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
    val selectedColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Column(modifier = modifier.fillMaxWidth()) {
        val highlighted = selectedIndex?.let { buckets.getOrNull(it) }
        if (highlighted != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = highlighted.fullLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "${highlighted.count} transaction${if (highlighted.count == 1) "" else "s"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        )
                    }
                    Text(
                        text = Formatters.formatInr(highlighted.amount),
                        style = TabularAmountTitle,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(142.dp)
                    .align(Alignment.TopCenter)
            ) {
                val h = size.height
                val w = size.width
                listOf(0.25f, 0.5f, 0.75f, 1f).forEach { frac ->
                    val y = h * (1f - frac)
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                buckets.forEachIndexed { index, bucket ->
                    val targetFraction = (bucket.amount / maxAmount).toFloat().coerceIn(0f, 1f)
                    val animFraction by animateFloatAsState(
                        targetValue = targetFraction,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        ),
                        label = "bar_$index"
                    )
                    val isSelected = selectedIndex == index
                    val barColor = when {
                        isSelected -> selectedColor
                        selectedIndex != null -> mutedColor
                        bucket.amount > 0.0 -> primaryColor
                        else -> gridColor
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                onSelectIndex(if (isSelected) null else index)
                            }
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(136.dp),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth(if (buckets.size > 9) 0.72f else 0.54f)
                                    .height(136.dp)
                            ) {
                                val minBarPx = if (bucket.amount > 0.0) 8.dp.toPx() else 3.dp.toPx()
                                val barHeight = (size.height * animFraction).coerceAtLeast(minBarPx)
                                val top = size.height - barHeight
                                drawRoundRect(
                                    color = barColor,
                                    topLeft = Offset(0f, top),
                                    size = Size(size.width, barHeight),
                                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = bucket.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Clip,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TimeOfDaySpendChart(
    buckets: List<TimeOfDayBucket>,
    selectedIndex: Int?,
    onSelectIndex: (Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val maxAmount = (buckets.maxOfOrNull { it.amount } ?: 0.0).coerceAtLeast(1.0)
    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val mutedColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val highlighted = selectedIndex?.let { buckets.getOrNull(it) }
        if (highlighted != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "${highlighted.slot.shortLabel} (${highlighted.slot.rangeLabel})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "${highlighted.count} txns • ${highlighted.sharePercent.toInt()}% of spend",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                        )
                    }
                    Text(
                        text = Formatters.formatInr(highlighted.amount),
                        style = TabularAmountTitle,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(172.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            buckets.forEachIndexed { index, bucket ->
                val targetFraction = (bucket.amount / maxAmount).toFloat().coerceIn(0f, 1f)
                val animFraction by animateFloatAsState(
                    targetValue = targetFraction,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "tod_$index"
                )
                val isSelected = selectedIndex == index
                val barColor = when {
                    isSelected -> tertiaryColor
                    selectedIndex != null -> mutedColor
                    bucket.amount > 0.0 -> primaryColor
                    else -> gridColor
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectIndex(if (isSelected) null else index) }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Text(
                        text = "${bucket.sharePercent.toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(114.dp),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth(0.62f)
                                .height(114.dp)
                        ) {
                            val minBarPx = if (bucket.amount > 0.0) 8.dp.toPx() else 3.dp.toPx()
                            val barHeight = (size.height * animFraction).coerceAtLeast(minBarPx)
                            drawRoundRect(
                                color = barColor,
                                topLeft = Offset(0f, size.height - barHeight),
                                size = Size(size.width, barHeight),
                                cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = bucket.slot.shortLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun DayOfWeekSpendChart(
    buckets: List<DayOfWeekBucket>,
    selectedIndex: Int?,
    onSelectIndex: (Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val maxAmount = (buckets.maxOfOrNull { it.amount } ?: 0.0).coerceAtLeast(1.0)
    val weekdayColor = MaterialTheme.colorScheme.primary
    val weekendColor = MaterialTheme.colorScheme.tertiary
    val mutedColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val highlighted = selectedIndex?.let { buckets.getOrNull(it) }
        if (highlighted != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "${highlighted.fullDayName}${if (highlighted.isWeekend) " (Weekend)" else ""}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "${highlighted.count} txns • ${highlighted.sharePercent.toInt()}% of period spend",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                        )
                    }
                    Text(
                        text = Formatters.formatInr(highlighted.amount),
                        style = TabularAmountTitle,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(172.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            buckets.forEachIndexed { index, bucket ->
                val targetFraction = (bucket.amount / maxAmount).toFloat().coerceIn(0f, 1f)
                val animFraction by animateFloatAsState(
                    targetValue = targetFraction,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "dow_$index"
                )
                val isSelected = selectedIndex == index
                val activeBaseColor = if (bucket.isWeekend) weekendColor else weekdayColor
                val barColor = when {
                    isSelected -> activeBaseColor
                    selectedIndex != null -> mutedColor
                    bucket.amount > 0.0 -> activeBaseColor
                    else -> gridColor
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectIndex(if (isSelected) null else index) }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(132.dp),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth(0.58f)
                                .height(132.dp)
                        ) {
                            val minBarPx = if (bucket.amount > 0.0) 8.dp.toPx() else 3.dp.toPx()
                            val barHeight = (size.height * animFraction).coerceAtLeast(minBarPx)
                            drawRoundRect(
                                color = barColor,
                                topLeft = Offset(0f, size.height - barHeight),
                                size = Size(size.width, barHeight),
                                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = bucket.shortLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSelected || bucket.isWeekend) FontWeight.Bold else FontWeight.Medium,
                        color = if (bucket.isWeekend) weekendColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun CumulativeSpendLineChart(
    points: List<CumulativeSpendPoint>,
    selectedIndex: Int?,
    onSelectIndex: (Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    if (points.isEmpty()) return
    val maxVal = points.maxOfOrNull { maxOf(it.currentCumulative, it.previousCumulative) }
        ?.coerceAtLeast(1.0) ?: 1.0
    val primaryColor = MaterialTheme.colorScheme.primary
    val prevLineColor = MaterialTheme.colorScheme.outline
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    val highlighted = selectedIndex?.let { points.getOrNull(it) } ?: points.lastOrNull()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (highlighted != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Cumulative up to ${highlighted.fullLabel}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "Prev period at this point: ${Formatters.formatInr(highlighted.previousCumulative)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                        )
                    }
                    Text(
                        text = Formatters.formatInr(highlighted.currentCumulative),
                        style = TabularAmountTitle,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(168.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(138.dp)
                    .align(Alignment.TopCenter)
            ) {
                val w = size.width
                val h = size.height
                listOf(0.25f, 0.5f, 0.75f, 1f).forEach { frac ->
                    val y = h * (1f - frac)
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                val count = points.size
                val stepX = if (count > 1) w / (count - 1).toFloat() else w / 2f

                // Draw previous period dashed line
                if (points.any { it.previousCumulative > 0.0 }) {
                    val prevPath = Path()
                    points.forEachIndexed { idx, pt ->
                        val x = if (count > 1) idx * stepX else w / 2f
                        val y = h - ((pt.previousCumulative / maxVal).toFloat().coerceIn(0f, 1f) * (h - 12.dp.toPx()))
                        if (idx == 0) prevPath.moveTo(x, y) else prevPath.lineTo(x, y)
                    }
                    drawPath(
                        path = prevPath,
                        color = prevLineColor,
                        style = Stroke(
                            width = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                        )
                    )
                }

                // Draw current cumulative area + solid line
                val linePath = Path()
                val areaPath = Path()
                points.forEachIndexed { idx, pt ->
                    val x = if (count > 1) idx * stepX else w / 2f
                    val y = h - ((pt.currentCumulative / maxVal).toFloat().coerceIn(0f, 1f) * (h - 12.dp.toPx()))
                    if (idx == 0) {
                        linePath.moveTo(x, y)
                        areaPath.moveTo(x, h)
                        areaPath.lineTo(x, y)
                    } else {
                        linePath.lineTo(x, y)
                        areaPath.lineTo(x, y)
                    }
                    if (idx == count - 1) {
                        areaPath.lineTo(x, h)
                        areaPath.close()
                    }
                }

                drawPath(
                    path = areaPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            primaryColor.copy(alpha = 0.28f),
                            primaryColor.copy(alpha = 0.02f)
                        )
                    )
                )

                drawPath(
                    path = linePath,
                    color = primaryColor,
                    style = Stroke(
                        width = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )

                points.forEachIndexed { idx, pt ->
                    val x = if (count > 1) idx * stepX else w / 2f
                    val y = h - ((pt.currentCumulative / maxVal).toFloat().coerceIn(0f, 1f) * (h - 12.dp.toPx()))
                    val isSelected = selectedIndex == idx
                    drawCircle(
                        color = if (isSelected) Color.White else primaryColor,
                        radius = if (isSelected) 6.dp.toPx() else 4.dp.toPx(),
                        center = Offset(x, y)
                    )
                    if (isSelected) {
                        drawCircle(
                            color = primaryColor,
                            radius = 6.dp.toPx(),
                            center = Offset(x, y),
                            style = Stroke(width = 2.5.dp.toPx())
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                points.forEachIndexed { idx, pt ->
                    val isSelected = selectedIndex == idx
                    Text(
                        text = pt.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onSelectIndex(if (isSelected) null else idx) }
                            .padding(vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun CategoryDonutChart(
    items: List<CategoryBreakdownItem>,
    totalSpent: Double,
    modifier: Modifier = Modifier
) {
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    Box(
        modifier = modifier.size(168.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(168.dp)) {
            val strokePx = 22.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            val topLeft = Offset(inset, inset)

            if (items.isEmpty() || totalSpent <= 0.0) {
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            } else {
                var startAngle = -90f
                val gapDegrees = if (items.size > 1) 3.5f else 0f
                items.forEach { item ->
                    val sweep = ((item.amount / totalSpent).toFloat() * 360f - gapDegrees).coerceAtLeast(2f)
                    drawArc(
                        color = item.category.color,
                        startAngle = startAngle,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Butt)
                    )
                    startAngle += sweep + gapDegrees
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "Total",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = Formatters.formatCompactInr(totalSpent),
                style = TabularAmountTitle,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun PaymentSourceProportionalBar(
    items: List<PaymentSourceBreakdownItem>,
    totalSpent: Double,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty() || totalSpent <= 0.0) return
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items.forEach { item ->
                val weight = (item.amount / totalSpent).toFloat().coerceAtLeast(0.02f)
                Box(
                    modifier = Modifier
                        .weight(weight)
                        .height(14.dp)
                        .background(item.source.accentColor)
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(item.source.accentColor)
                        )
                        Text(
                            text = item.source.displayName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "(${item.count})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "${item.sharePercent.toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = Formatters.formatInr(item.amount),
                            style = TabularAmountSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
