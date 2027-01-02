package com.pixelguard.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * High-contrast, clearly bordered option selector box designed to remain unmistakable
 * across all light and dark themes (Charcoal, AMOLED Pure Black, Midnight Blue, Material You)
 * and on top of both `surfaceVariant` and `primaryContainer` cards.
 */
@Composable
fun PixelOptionChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onPrimaryContainer: Boolean = false,
    showCheckIcon: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    val alpha = if (enabled) 1f else 0.42f

    val containerColor = when {
        selected -> cs.primary.copy(alpha = alpha)
        onPrimaryContainer -> cs.surface.copy(alpha = 0.84f * alpha)
        else -> cs.surface.copy(alpha = 0.92f * alpha)
    }

    val contentColor = when {
        selected -> cs.onPrimary.copy(alpha = alpha)
        else -> cs.onSurface.copy(alpha = alpha)
    }

    val borderColor = when {
        selected -> cs.primary.copy(alpha = alpha)
        onPrimaryContainer -> cs.primary.copy(alpha = 0.70f * alpha)
        else -> cs.outline.copy(alpha = 0.90f * alpha)
    }

    Surface(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(if (selected) 2.dp else 1.5.dp, borderColor),
        tonalElevation = if (selected) 2.dp else 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingIcon != null) {
                leadingIcon()
            } else if (selected && showCheckIcon) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
