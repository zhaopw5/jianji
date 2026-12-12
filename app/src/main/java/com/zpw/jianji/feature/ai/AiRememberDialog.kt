package com.zpw.jianji.feature.ai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zpw.jianji.R
import com.zpw.jianji.core.ai.AiMemoryKind
import com.zpw.jianji.ui.Muted

@Composable
fun AiRememberDialog(
    initial: String,
    onDismiss: () -> Unit,
    onSave: (AiMemoryKind, String) -> Unit
) {
    var text by remember { mutableStateOf(initial.take(500)) }
    var kind by remember { mutableStateOf(AiMemoryKind.USER) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ai_remember_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.ai_remember_hint), color = Muted, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = kind == AiMemoryKind.USER,
                        onClick = { kind = AiMemoryKind.USER },
                        label = { Text(stringResource(R.string.ai_memory_user)) }
                    )
                    FilterChip(
                        selected = kind == AiMemoryKind.MEMORY,
                        onClick = { kind = AiMemoryKind.MEMORY },
                        label = { Text(stringResource(R.string.ai_memory_assistant)) }
                    )
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(500) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(10.dp)
                )
            }
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { onSave(kind, text.trim()) }) {
                Text(stringResource(R.string.common_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } }
    )
}
