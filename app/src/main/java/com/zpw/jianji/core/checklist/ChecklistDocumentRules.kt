package com.zpw.jianji.core.checklist

import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.PreviewEntry

/**
 * Checklist invariants shared by ordinary saves, encrypted saves/unlocks and backup restore.
 * Capacity and ordinary Text/Picture limits stay in BackupLimits/Repository; this is the
 * checklist-specific layer that must not differ by storage path.
 */
object ChecklistDocumentRules {
    fun validate(record: PreviewEntry) {
        val checklists = record.document().filterIsInstance<DocumentBlock.Checklist>()
        require(checklists.size <= 1) { "一条随手记最多只能有一个待办清单" }
        require(record.date == null || checklists.isEmpty()) { "待办清单只能用于随手记" }
        checklists.forEach(ChecklistCodec::validate)
    }
}
