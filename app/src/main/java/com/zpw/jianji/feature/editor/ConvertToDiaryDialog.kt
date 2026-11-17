package com.zpw.jianji.feature.editor

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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
    AlertDialog(onDismissRequest = onDismiss, title = { Text("转成日记") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = {
                DatePickerDialog(context, { _, year, month, day ->
                    dateText = LocalDate.of(year, month + 1, day).toString(); error = null
                }, date.year, date.monthValue - 1, date.dayOfMonth).apply {
                    datePicker.maxDate = System.currentTimeMillis()
                }.show()
            }, modifier = Modifier.fillMaxWidth()) { Text("日记日期：$dateText") }
            Text(when {
                existing?.locked == true -> "这一天的日记已加密，不能追加内容。请选择其他日期。"
                existing != null -> "这一天已有日记。随手记的标题和正文将追加到日记末尾，已有内容保持不变。"
                else -> "将保留标题和正文，转为这一天的日记。"
            })
            Text("转换成功后，原随手记将从随手记列表移走，已有日记内容保持不变。", style = MaterialTheme.typography.bodySmall)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = {
        TextButton(enabled = existing?.locked != true && !state.busy, onClick = {
            val expectedRevision = existing?.revision
            scope.launch {
            when (state.convertNoteToDiary(date, append = existing != null, expectedTargetRevision = expectedRevision)) {
                ConversionResult.SUCCESS -> onDismiss()
                ConversionResult.LOCKED -> error = "这一天的日记已加密，请另选日期。"
                ConversionResult.FUTURE_DATE -> error = "不能选择未来日期。"
                ConversionResult.CONFLICT -> error = "日记已发生变化，请重新确认。"
                ConversionResult.NOT_A_NOTE -> error = "这条随手记已不存在或已经转换。"
                ConversionResult.TOO_MANY_IMAGES -> error = "合并后超过 12 张图片，请选择其他日期。"
            }
            }
        }) { Text(if (existing != null) "追加到当天日记" else "确认转换") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } })
}
