package com.zpw.jianji.feature.checklist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zpw.jianji.R
import com.zpw.jianji.prototype.ChecklistGroup
import com.zpw.jianji.prototype.ChecklistItem
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.hasContent
import com.zpw.jianji.ui.Ink
import com.zpw.jianji.ui.Muted
import com.zpw.jianji.ui.Pine
import com.zpw.jianji.ui.InfoNote

private fun validGroups(checklist: DocumentBlock.Checklist): List<Pair<ChecklistGroup, List<ChecklistItem>>> =
    checklist.groups.map { group -> group to group.items.filter { it.hasContent() } }
        .filter { (group, items) -> group.title.isNotBlank() || items.isNotEmpty() }

val ChecklistGroupPalette = listOf("#FFF3B0", "#DFF3E4", "#E3EEFF", "#FFE4E1", "#F0E6FF", "#F5F0E6")

fun checklistGroupColor(group: ChecklistGroup): Color = with(com.zpw.jianji.ui.JianjiThemeState) {
    groupColor(
        runCatching {
            Color(android.graphics.Color.parseColor(group.color ?: "#F5F0E6"))
        }.getOrDefault(Color(0xFFF5F0E6))
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChecklistReadView(
    checklist: DocumentBlock.Checklist,
    overrides: Map<String, Boolean>,
    enabled: Boolean,
    onToggle: (blockId: String, itemId: String, completed: Boolean) -> Unit
) {
    val groups = validGroups(checklist)
    val items = groups.flatMap { it.second }
    val completed = items.count { item ->
        overrides[checklistItemKey(checklist.id, item.id)] ?: item.completed
    }
    var sourceExpanded by remember(checklist.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().testTag("checklist-read"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(R.string.checklist_progress, completed, items.size),
            style = MaterialTheme.typography.bodySmall,
            color = Pine
        )
        groups.forEach { (group, groupItems) ->
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (group.title.isNotBlank()) {
                    Text(
                        group.title,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.fillMaxWidth().background(checklistGroupColor(group)).padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
                groupItems.forEach { item ->
                    val checked = overrides[checklistItemKey(checklist.id, item.id)] ?: item.completed
                    Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.Top) {
                        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { if (enabled) onToggle(checklist.id, item.id, it) },
                                enabled = enabled,
                                modifier = Modifier.size(24.dp).padding(top = 2.dp).testTag("checklist-checkbox-${item.id}")
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        Column(Modifier.weight(1f).padding(top = 1.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (item.text.isNotBlank()) {
                                Text(
                                    item.text,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (checked) Muted else Ink,
                                    textDecoration = if (checked) TextDecoration.LineThrough else null
                                )
                            }
                        }
                    }
                }
            }
        }
        checklist.sourceText?.takeIf { it.isNotBlank() }?.let { source ->
            TextButton(
                onClick = { sourceExpanded = !sourceExpanded },
                modifier = Modifier.testTag("checklist-source-toggle")
            ) { Text(stringResource(if (sourceExpanded) R.string.checklist_source_hide else R.string.checklist_source_show)) }
            if (sourceExpanded) {
                Text(
                    stringResource(R.string.checklist_source_prefix, source),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@Composable
fun ChecklistQueueStatus(status: ChecklistSaveStatus, error: String?) {
    when (status) {
        ChecklistSaveStatus.SAVING -> Text(stringResource(R.string.checklist_saving), style = MaterialTheme.typography.bodySmall, color = Muted)
        ChecklistSaveStatus.SAVED -> Text(stringResource(R.string.checklist_saved), style = MaterialTheme.typography.bodySmall, color = Pine)
        ChecklistSaveStatus.FAILED -> InfoNote(error ?: stringResource(R.string.checklist_save_failed))
        ChecklistSaveStatus.IDLE -> Unit
    }
}

@Composable
fun ChecklistCardSummary(checklist: DocumentBlock.Checklist) {
    val groups = validGroups(checklist)
    val items = groups.flatMap { it.second }
    val completed = items.count { it.completed }
    val title = groups.firstOrNull { it.first.title.isNotBlank() }?.first?.title ?: stringResource(R.string.checklist_default_title)
    Text(
        stringResource(R.string.checklist_summary, title, completed, items.size),
        style = MaterialTheme.typography.bodyMedium,
        color = Pine,
        maxLines = 1
    )
}
