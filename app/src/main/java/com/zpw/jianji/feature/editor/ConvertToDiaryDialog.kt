package com.zpw.jianji.feature.editor

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zpw.jianji.R
import com.zpw.jianji.prototype.*
import java.time.LocalDate
import kotlinx.coroutines.launch

@Composable
fun ConvertToDiaryDialog(state: RecordState, onDismiss: () -> Unit) {
    var dateText by rememberSaveable { mutableStateOf(state.today.toString()) }
    val date = LocalDate.parse(dateText)
    val existing = state.entries.firstOrNull { it.date == date }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.convert_title)) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = {
                DatePickerDialog(context, { _, year, month, day ->
                    dateText = LocalDate.of(year, month + 1, day).toString(); error = null
                }, date.year, date.monthValue - 1, date.dayOfMonth).apply {
                    datePicker.maxDate = System.currentTimeMillis()
                }.show()
            }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.convert_date, dateText)) }
            Text(when {
                existing?.locked == true -> stringResource(R.string.convert_locked)
                existing != null -> stringResource(R.string.convert_append)
                else -> stringResource(R.string.convert_new)
            })
            Text(stringResource(R.string.convert_success_hint), style = MaterialTheme.typography.bodySmall)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = {
        TextButton(enabled = existing?.locked != true && !state.busy, onClick = {
            val expectedRevision = existing?.revision
            scope.launch {
            when (state.convertNoteToDiary(date, append = existing != null, expectedTargetRevision = expectedRevision)) {
                ConversionResult.SUCCESS -> onDismiss()
                ConversionResult.LOCKED -> error = context.getString(R.string.convert_pick_other)
                ConversionResult.FUTURE_DATE -> error = context.getString(R.string.convert_future)
                ConversionResult.CONFLICT -> error = context.getString(R.string.convert_changed)
                ConversionResult.NOT_A_NOTE -> error = context.getString(R.string.convert_missing)
            }
            }
        }) { Text(stringResource(if (existing != null) R.string.convert_append_action else R.string.convert_confirm)) }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } })
}
