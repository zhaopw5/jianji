package com.zpw.jianji.core.checklist

import com.zpw.jianji.core.ai.OrganizedChecklist
import com.zpw.jianji.prototype.ChecklistGroup
import com.zpw.jianji.prototype.ChecklistItem
import com.zpw.jianji.prototype.DocumentBlock
import java.util.UUID

/**
 * Appends AI-organized sections to an existing checklist as new groups.
 * The original groups, their colors and completed states are preserved.
 */
fun DocumentBlock.Checklist.appendOrganized(
    organized: OrganizedChecklist,
    sourceText: String,
    defaultGroupTitle: String
): Pair<DocumentBlock.Checklist, Int> {
    val newGroups = organized.sections.mapNotNull { section ->
        val items = section.items
            .filter { it.text.isNotBlank() }
            .map { ChecklistItem(UUID.randomUUID().toString(), it.text, completed = false) }
        if (items.isEmpty()) null
        else ChecklistGroup(
            id = UUID.randomUUID().toString(),
            title = section.title.ifBlank { defaultGroupTitle },
            items = items
        )
    }
    val itemCount = newGroups.sumOf { it.items.size }
    if (itemCount == 0) return this to 0
    val oldSource = this.sourceText?.trim().orEmpty()
    val addedSource = sourceText.trim()
    val mergedSource = when {
        oldSource.isBlank() -> addedSource
        addedSource.isBlank() -> oldSource
        else -> "$oldSource\n\n$addedSource"
    }
    val safeSource = if (mergedSource.length <= ChecklistLimits.MAX_SOURCE_CHARS) mergedSource
    else oldSource.ifBlank { addedSource.take(ChecklistLimits.MAX_SOURCE_CHARS) }
    return copy(groups = groups + newGroups, sourceText = safeSource.ifBlank { null }) to itemCount
}
