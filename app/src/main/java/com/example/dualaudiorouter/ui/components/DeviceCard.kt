package com.example.dualaudiorouter.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.SpeakerPhone
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.dualaudiorouter.model.AudioDeviceGroup
import com.example.dualaudiorouter.model.AudioEndpoint
import com.example.dualaudiorouter.model.DeviceCategory

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeviceCard(
    group: AudioDeviceGroup,
    selected: Boolean,
    selectedEndpointId: Int?,
    onSelectGroup: () -> Unit,
    onSelectEndpoint: (AudioEndpoint) -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        animationSpec = tween(durationMillis = 220),
        label = "cardContainer"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        },
        animationSpec = tween(durationMillis = 220),
        label = "cardBorder"
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        tonalElevation = if (selected) 2.dp else 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .clickable(onClick = onSelectGroup)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = iconForCategory(group.category),
                            contentDescription = null,
                            tint = if (selected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = group.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = group.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            if (selected && group.hasMultipleEndpoints) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(top = 10.dp)
                ) {
                    group.endpoints.forEachIndexed { index, endpoint ->
                        val isEndpointSelected = endpoint.id == selectedEndpointId
                        val chipLabel = if (group.isBluetooth) {
                            endpoint.typeLabel.removePrefix("Bluetooth ").trim()
                        } else {
                            "${endpoint.typeLabel} #${index + 1}"
                        }
                        FilterChip(
                            selected = isEndpointSelected,
                            onClick = { onSelectEndpoint(endpoint) },
                            label = { Text(chipLabel, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }
            }
        }
    }
}

fun iconForCategory(category: DeviceCategory): ImageVector = when (category) {
    DeviceCategory.WIRED_HEADSET_MIC -> Icons.Rounded.HeadsetMic
    DeviceCategory.PHONE_MIC -> Icons.Rounded.Mic
    DeviceCategory.BLUETOOTH_MIC,
    DeviceCategory.BLUETOOTH_OUTPUT -> Icons.Rounded.BluetoothAudio
    DeviceCategory.WIRED_HEADPHONES -> Icons.Rounded.Headphones
    DeviceCategory.PHONE_SPEAKER -> Icons.Rounded.SpeakerPhone
    DeviceCategory.PHONE_EARPIECE -> Icons.Rounded.Hearing
    DeviceCategory.USB_AUDIO -> Icons.Rounded.Usb
    DeviceCategory.OTHER -> Icons.Rounded.SpeakerPhone
}
