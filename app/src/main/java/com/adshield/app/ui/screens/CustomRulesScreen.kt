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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import com.adshield.app.database.entities.CustomRuleEntity
import com.adshield.app.ui.components.AdShieldTopBar
import com.adshield.app.ui.components.GlassSwitch
import com.adshield.app.ui.components.SectionCard
import com.adshield.app.ui.components.StatusPill
import com.adshield.app.ui.theme.LocalGlassPalette

@Composable
fun CustomRulesScreen(
    rules: List<CustomRuleEntity>,
    onBack: () -> Unit,
    onAddRule: (pattern: String, isAllow: Boolean, note: String, onResult: (String?) -> Unit) -> Unit,
    onToggleRule: (Long, Boolean) -> Unit,
    onDeleteRule: (CustomRuleEntity) -> Unit
) {
    val glass = LocalGlassPalette.current
    var showAdd by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        AdShieldTopBar(
            title = "Always Allow or Block",
            onBack = onBack,
            actions = {
                IconButton(onClick = { showAdd = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add custom rule")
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
                Text(
                    text = "Allow rules override blocklists.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            if (rules.isEmpty()) {
                item {
                    SectionCard(contentPadding = 20) {
                        Text("No custom rules yet", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Tap + above to allow a site that isn't loading right, or block a specific site.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            items(rules, key = { it.id }) { rule ->
                SectionCard(contentPadding = 16) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            StatusPill(
                                text = if (rule.isAllow) "Allow" else "Block",
                                color = if (rule.isAllow) glass.activeGreen else glass.destructive
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                rule.pattern,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (rule.note.isNotBlank()) {
                                Text(
                                    rule.note,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        GlassSwitch(checked = rule.enabled, onCheckedChange = { onToggleRule(rule.id, it) })
                        IconButton(onClick = { onDeleteRule(rule) }, modifier = Modifier.size(34.dp)) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete rule",
                                tint = glass.destructive,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showAdd) {
        var pattern by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        var isAllow by remember { mutableStateOf(true) }
        var err by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Add custom rule") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = isAllow,
                            onClick = { isAllow = true },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                        ) { Text("Allow") }
                        SegmentedButton(
                            selected = !isAllow,
                            onClick = { isAllow = false },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                        ) { Text("Block") }
                    }
                    OutlinedTextField(
                        value = pattern,
                        onValueChange = { pattern = it; err = null },
                        label = { Text("Domain or rule") },
                        placeholder = { Text("example.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Optional note") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (err != null) {
                        Text(err!!, style = MaterialTheme.typography.bodySmall, color = glass.destructive)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onAddRule(pattern, isAllow, note) { resultErr ->
                            if (resultErr == null) showAdd = false else err = resultErr
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAdd = false }) { Text("Cancel") }
            }
        )
    }
}
