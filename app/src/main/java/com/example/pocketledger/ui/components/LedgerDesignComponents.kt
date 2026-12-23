package com.example.pocketledger.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pocketledger.DayTransactionGroup
import com.example.pocketledger.formatMoney
import com.example.pocketledger.ui.theme.LedgerMoneyStyles
import com.example.pocketledger.ui.theme.LedgerTheme
import kotlin.math.abs

@Composable
fun LedgerCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val border = BorderStroke(1.dp, borderColor)
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = containerColor,
            border = border,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Column(content = content)
        }
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = containerColor,
            border = border,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Column(content = content)
        }
    }
}

@Composable
fun CurrencyBadge(
    code: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        tonalElevation = 0.dp
    ) {
        Text(
            text = code,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.3.sp
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun RateStatusBadge(
    label: String,
    isEstimated: Boolean,
    modifier: Modifier = Modifier
) {
    val ledgerColors = LedgerTheme.colors
    val bgColor = if (isEstimated) ledgerColors.estimatedContainer else MaterialTheme.colorScheme.surfaceVariant
    val textColor = if (isEstimated) ledgerColors.estimated else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = bgColor,
        tonalElevation = 0.dp
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = textColor,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
        )
    }
}

@Composable
fun CategoryAvatar(
    category: String,
    color: Color,
    modifier: Modifier = Modifier,
    emoji: String? = null,
    size: Dp = 38.dp
) {
    val hasEmoji = !emoji.isNullOrBlank()
    val displayText = if (hasEmoji) {
        emoji!!
    } else {
        category.trim().firstOrNull()?.uppercase() ?: "•"
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = displayText,
            color = color,
            fontWeight = FontWeight.SemiBold,
            fontSize = if (hasEmoji) 18.sp else 14.sp
        )
    }
}

@Composable
fun DateSectionHeader(
    group: DayTransactionGroup,
    modifier: Modifier = Modifier
) {
    val ledgerColors = LedgerTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = group.title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (group.totalExpenseCents > 0L) {
                Text(
                    text = "支 ${formatMoney(group.totalExpenseCents, "¥")}",
                    style = LedgerMoneyStyles.caption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (group.totalIncomeCents > 0L) {
                Text(
                    text = "收 ${formatMoney(group.totalIncomeCents, "¥")}",
                    style = LedgerMoneyStyles.caption,
                    color = ledgerColors.income
                )
            }
        }
    }
}

fun categoryAccentColor(category: String, palette: List<Color>): Color {
    if (palette.isEmpty()) return Color.Unspecified
    val index = abs(category.hashCode()) % palette.size
    return palette[index]
}
