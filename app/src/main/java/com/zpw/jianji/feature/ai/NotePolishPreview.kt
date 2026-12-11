package com.zpw.jianji.feature.ai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.zpw.jianji.R
import com.zpw.jianji.core.ai.PolishedNote
import com.zpw.jianji.ui.Ink
import com.zpw.jianji.ui.Muted
import com.zpw.jianji.ui.Pine

@Composable
fun NotePolishPreviewDialog(
    note: PolishedNote,
    mode: String = "polish",
    onCancel: () -> Unit,
    onSave: (title: String, body: String) -> Unit,
    onRefine: (title: String, body: String) -> Unit
) {
    var title by remember(note) { mutableStateOf(note.title) }
    var body by remember(note) { mutableStateOf(note.body) }
    Dialog(onDismissRequest = onCancel) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier.fillMaxWidth().fillMaxHeight(0.9f).verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val condense = mode == "condense"
                Text(stringResource(if (condense) R.string.ai_condense_preview_title else R.string.ai_polish_preview_title), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(if (condense) R.string.ai_condense_preview_hint else R.string.ai_polish_preview_hint),
                    color = Muted,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(stringResource(R.string.ai_polish_title_label), style = MaterialTheme.typography.labelMedium, color = Muted)
                BasicTextField(
                    value = title,
                    onValueChange = { if (it.length <= 200) title = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.titleMedium.copy(color = Ink),
                    cursorBrush = SolidColor(Pine)
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(stringResource(R.string.ai_polish_body_label), style = MaterialTheme.typography.labelMedium, color = Muted)
                BasicTextField(
                    value = body,
                    onValueChange = { if (it.length <= 10_000) body = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ink),
                    cursorBrush = SolidColor(Pine)
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onCancel) { Text(stringResource(R.string.common_cancel)) }
                    TextButton(
                        onClick = { onRefine(title, body) },
                        enabled = body.isNotBlank()
                    ) { Text(stringResource(R.string.ai_refine)) }
                    TextButton(
                        onClick = { onSave(title, body) },
                        enabled = body.isNotBlank()
                    ) { Text(stringResource(if (mode == "condense") R.string.ai_condense_save else R.string.ai_polish_save)) }
                }
            }
        }
    }
}
