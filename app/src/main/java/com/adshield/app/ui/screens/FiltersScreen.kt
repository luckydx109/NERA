package com.adshield.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.adshield.app.database.entities.FilterListEntity
import com.adshield.app.filtering.rules.RuleCategory
import com.adshield.app.ui.components.AdShieldTopBar
import com.adshield.app.ui.components.GlassSwitch
import com.adshield.app.ui.components.SectionCard
import com.adshield.app.ui.liquid.LocalBottomBarPadding
import com.adshield.app.ui.theme.LocalGlassPalette
import com.adshield.app.utils.FormatUtils

@Composable
fun FiltersScreen(
    filterLists: List<FilterListEntity>,
    activeRuleCount: Int,
    isUpdating: Boolean,
    lastUpdateMessage: String?,
    onToggleList: (String, Boolean) -> Unit,
    onUpdateAll: () -> Unit,
    onUpdateSingle: (String) -> Unit,
    onAddCustom: (name: String, url: String, category: RuleCategory, onResult: (String?) -> Unit) -> Unit,
    onRemoveCustom: (FilterListEntity) -> Unit,
    onRestoreDefaults: () -> Unit
) {
    val glass = LocalGlassPalette.current
    var showAddDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        AdShieldTopBar(
            title = "Filters",
            actions = {
                TextButton(onClick = onUpdateAll, enabled = !isUpdating) {
                    if (isUpdating) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Update")
                    }
                }
                IconButton(onClick = { showAddDialog = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add custom filter URL")
                }
            }
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SectionCard(contentPadding = 16) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${FormatUtils.formatCount(activeRuleCount.toLong())} active rules",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${filterLists.count { it.enabled }} of ${filterLists.size} lists on",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = onRestoreDefaults, enabled = !isUpdating) {
                            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Reset")
                        }
                    }
                    if (!lastUpdateMessage.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = lastUpdateMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = glass.activeGreen
                        )
                    }
                }
            }

            items(filterLists, key = { it.id }) { list ->
                SectionCard(contentPadding = 16) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = list.name,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = list.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        GlassSwitch(checked = list.enabled, onCheckedChange = { onToggleList(list.id, it) })
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (list.ruleCount > 0)
                                "${FormatUtils.formatCount(list.ruleCount.toLong())} rules · ${FormatUtils.formatTimestamp(list.lastUpdatedMs)}"
                            else
                                "Not downloaded",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!list.isDefault) {
                            IconButton(
                                onClick = { onRemoveCustom(list) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove ${list.name}",
                                    tint = glass.destructive,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    if (!list.lastError.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = glass.destructive,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = list.lastError,
                                style = MaterialTheme.typography.labelSmall,
                                color = glass.destructive,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp + LocalBottomBarPadding.current)) }
        }
    }

    if (showAddDialog) {
        AddCustomFilterDialog(
            onDismiss = { showAddDialog = false },
            onConfirm = { name, url, category, onResult ->
                onAddCustom(name, url, category) { err ->
                    onResult(err)
                    if (err == null) showAddDialog = false
                }
            }
        )
    }
}

@Composable
private fun AddCustomFilterDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, url: String, category: RuleCategory, onResult: (String?) -> Unit) -> Unit
) {
    val glass = LocalGlassPalette.current
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("https://") }
    var category by remember { mutableStateOf(RuleCategory.AD) }
    var error by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        title = { Text("Add filter list") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text("List name") },
                    singleLine = true,
                    enabled = !submitting,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it; error = null },
                    label = { Text("HTTPS URL") },
                    singleLine = true,
                    enabled = !submitting,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(RuleCategory.AD, RuleCategory.TRACKER, RuleCategory.MALWARE).forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            enabled = !submitting,
                            onClick = { category = cat },
                            label = { Text(cat.name.lowercase().replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }
                if (error != null) {
                    Text(error!!, style = MaterialTheme.typography.bodySmall, color = glass.destructive)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !submitting,
                onClick = {
                    submitting = true
                    error = null
                    onConfirm(name, url, category) { err ->
                        submitting = false
                        if (err != null) error = err
                    }
                }
            ) {
                Text(if (submitting) "Adding…" else "Add")
            }
        },
        dismissButton = {
            TextButton(enabled = !submitting, onClick = onDismiss) { Text("Cancel") }
        }
    )
}
