package com.lechixy.lyri.components.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

@Composable
fun SettingCard(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    icon: Int? = null,
    leading: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    borderColor: Color = settingsOutlineColor,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    descriptionColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    onClick: (() -> Unit)? = null,
    rowModifier: Modifier = Modifier,
    onReset: (() -> Unit)? = null,
    badge: String? = null,
    action: @Composable (() -> Unit)? = null
) {
    val resolvedContainerColor = if (enabled) containerColor else containerColor.copy(alpha = containerColor.alpha * 0.5f)
    val resolvedBorderColor = if (enabled) borderColor else borderColor.copy(alpha = borderColor.alpha * 0.38f)

    SettingsCardSurface(
        modifier = modifier,
        containerColor = resolvedContainerColor,
        borderColor = resolvedBorderColor,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(rowModifier)
                .then(
                    if (onClick != null && enabled) Modifier.clickable(onClick = onClick) else Modifier
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (icon != null) {
                        SettingLeadingIcon(icon, enabled, iconTint)
                    }

                    leading?.invoke()

                    Column(modifier = Modifier.weight(1f)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (enabled) titleColor else titleColor.copy(alpha = 0.38f)
                            )
                            if (badge != null) {
                                val badgeColor = MaterialTheme.colorScheme.onSecondaryContainer
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = if (enabled) badgeColor else badgeColor.copy(alpha = 0.38f),
                                ) {
                                    Text(
                                        text = badge,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        }
                        if (description != null) {
                            Text(
                                text = description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (enabled) descriptionColor else descriptionColor.copy(alpha = 0.38f)
                            )
                        }
                    }
                }

                if (action != null) {
                    Spacer(modifier = Modifier.width(16.dp))
                    action()
                }
            }
            if (onReset != null) {
                Spacer(Modifier.width(4.dp))
                SettingResetButton(title, onReset, enabled)
            }
        }
    }
}

internal val settingsOutlineColor: Color
    @Composable get() = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)

@Composable
internal fun SettingsCardSurface(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    borderColor: Color = settingsOutlineColor,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, borderColor),
        content = content,
    )
}

@Composable
internal fun SettingLeadingIcon(
    icon: Int,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.primary
) {
    Icon(
        painter = painterResource(icon),
        contentDescription = null,
        tint = if (enabled) tint else tint.copy(alpha = tint.alpha * 0.38f),
        modifier = Modifier.padding(end = 16.dp).size(22.dp)
    )
}
