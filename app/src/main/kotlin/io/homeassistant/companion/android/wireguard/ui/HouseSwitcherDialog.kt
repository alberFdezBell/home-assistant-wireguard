package io.homeassistant.companion.android.wireguard.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.timoptr.mdiicons.Mdi
import io.github.timoptr.mdiicons.generated.Home
import io.github.timoptr.mdiicons.rememberImageVector
import io.homeassistant.companion.android.common.R as commonR

private val ACTIVE_GREEN_BG = Color(0xFF4CAF50).copy(alpha = 0.14f)
private val ACTIVE_GREEN_BORDER = Color(0xFF4CAF50).copy(alpha = 0.55f)

/**
 * Lightweight UI model representing a registered Home Assistant server in [HouseSwitcherDialog].
 */
data class HouseSwitcherItem(val serverId: Int, val serverName: String, val deviceName: String, val isActive: Boolean)

/**
 * Modal dialog allowing the user to switch cleanly between registered Home Assistant servers.
 */
@Composable
fun HouseSwitcherDialog(items: List<HouseSwitcherItem>, onSelectServer: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(commonR.string.house_switcher_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(items, key = { it.serverId }) { item ->
                    HouseServerCard(
                        item = item,
                        onClick = { onSelectServer(item.serverId) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(commonR.string.cancel))
            }
        },
    )
}

@Composable
private fun HouseServerCard(item: HouseSwitcherItem, onClick: () -> Unit) {
    val containerColor = if (item.isActive) ACTIVE_GREEN_BG else Color.Transparent
    val borderColor = if (item.isActive) {
        ACTIVE_GREEN_BORDER
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    OutlinedCard(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Mdi.Home.rememberImageVector(),
                contentDescription = null,
                tint = if (item.isActive) {
                    Color(0xFF2E7D32)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(28.dp),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.serverName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (item.isActive) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.deviceName.isNotBlank()) {
                    Text(
                        text = item.deviceName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
