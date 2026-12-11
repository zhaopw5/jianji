package com.zpw.jianji.feature.ai

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zpw.jianji.R
import com.zpw.jianji.ui.Muted

@Composable
fun AiRefineDialog(
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val required = stringResource(R.string.ai_refine_required)
    val tooLong = stringResource(R.string.ai_refine_too_long)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ai_refine_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.ai_refine_hint), color = Muted, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        error = if (it.length > 4000) tooLong else null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.ai_refine_placeholder)) },
                    minLines = 3,
                    maxLines = 6,
                    isError = error != null
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank() && text.length <= 4000,
                onClick = {
                    if (text.isBlank()) {
                        error = required
                    } else {
                        onSubmit(text.trim())
                    }
                }
            ) { Text(stringResource(R.string.ai_refine_action)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}
