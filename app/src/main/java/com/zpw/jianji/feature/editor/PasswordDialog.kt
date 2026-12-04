package com.zpw.jianji.feature.editor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import com.zpw.jianji.ui.InfoNote

@Composable
fun PasswordDialog(action: String, onDismiss: () -> Unit, hint: String? = null, onSubmit: (CharArray, CharArray, String) -> Unit) {
    var password by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var repeatNew by remember { mutableStateOf("") }
    var hintText by remember { mutableStateOf("") }
    var confirmed by remember { mutableStateOf(false) }
    var hintVisible by remember { mutableStateOf(false) }
    val title = when(action) { "setup" -> "设置加密密码"; "encrypt" -> "加密这条记录"; "change" -> "修改加密密码"; "remove" -> "解除加密"; "unlockImage" -> "输入密码以插入图片"; "rekey" -> "改用当前统一密码"; else -> "解锁记录" }
    AlertDialog(onDismissRequest = onDismiss, properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn), title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(when(action) {
                "setup" -> "设置至少10个字符的密码。忘记密码无法恢复，开发者也无法找回。"
                "encrypt", "change" -> "将保护标题、正文和图片，并清理应用内的旧恢复点、分享缓存和旧预览图片。相册原图、已导出的外部明文备份不会改变，请自行保管或删除。"
                "remove" -> "解除后标题、文字和图片将以普通明文保存。"
                "unlockImage" -> "系统选择图片时应用已自动锁定。输入原密码后，所选图片会直接加密加入这条记录，不写明文临时文件。"
                "rekey" -> "这条记录可能来自使用其他密码的导入备份。输入当前统一密码后，本条记录会重新加密；其他记录和旧备份不受影响。"
                else -> "恢复的加密记录需要原来的密码，与当前新设置的密码可能不同。"
            })
            if ((action == "unlock" || action == "unlockImage") && !hint.isNullOrBlank()) {
                TextButton(onClick = { hintVisible = !hintVisible }) { Text(if (hintVisible) "收起密码提示" else "查看密码提示") }
                if (hintVisible) InfoNote("密码提示：$hint\n提示不是密码，不能用于重置或找回密码；其他密码导入的记录不一定适用。")
            }
            OutlinedTextField(password, { if(it.length <= 256) password = it }, label = { Text(when(action) { "change" -> "旧密码"; "rekey" -> "当前统一密码"; else -> "密码" }) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false), visualTransformation = PasswordVisualTransformation(), singleLine = true)
            if(action == "setup" || action == "change") OutlinedTextField(second, { if(it.length <= 256) second = it }, label = { Text(if(action == "change") "新密码（至少10个字符）" else "再次输入密码") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false), visualTransformation = PasswordVisualTransformation(), singleLine = true)
            if(action == "change") OutlinedTextField(repeatNew, { if(it.length <= 256) repeatNew = it }, label = { Text("再次输入新密码") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false), visualTransformation = PasswordVisualTransformation(), singleLine = true)
            if (action == "setup" || action == "change") {
                OutlinedTextField(hintText, { if (it.length <= 200) hintText = it }, label = { Text("密码提示（可选）") }, singleLine = true)
                Text("提示保存在本机且未加密，不纳入记录备份。不要填写密码或高度敏感信息；其他密码导入的记录不一定适用。", style = MaterialTheme.typography.bodySmall, color = com.zpw.jianji.ui.Muted)
            }
            if(action != "unlock" && action != "unlockImage") Row { Checkbox(confirmed, { confirmed = it }); Text("我已理解密码无法找回及上述操作后果。", Modifier.padding(top = 8.dp)) }
        }
    }, confirmButton = { TextButton(enabled = password.isNotEmpty() && (action == "unlock" || action == "unlockImage" || confirmed) &&
        (action != "setup" || (password.length >= 10 && password == second)) && (action != "change" || (second.length >= 10 && second == repeatNew)) &&
        (action != "rekey" || password.length >= 10), onClick = {
            val first = password.toCharArray(); val next = second.toCharArray(); password = ""; second = ""; onSubmit(first, next, hintText); onDismiss()
        }) { Text("确认") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } })
}

@Composable
fun PasswordHintDialog(onDismiss: () -> Unit, onSubmit: (CharArray, String) -> Unit) {
    var password by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn), title = { Text("设置或修改密码提示") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("提示保存在本机且未加密，可在未解锁时查看，不纳入记录备份。不要填写密码或高度敏感信息。")
            OutlinedTextField(password, { if (it.length <= 256) password = it }, label = { Text("当前密码") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false), visualTransformation = PasswordVisualTransformation(), singleLine = true)
            OutlinedTextField(hint, { if (it.length <= 200) hint = it }, label = { Text("密码提示（留空表示清除）") }, singleLine = true)
            Text("提示只适用于当前统一密码；其他密码导入的加密记录不一定适用。", style = MaterialTheme.typography.bodySmall, color = com.zpw.jianji.ui.Muted)
        }
    }, confirmButton = { TextButton(enabled = password.isNotEmpty(), onClick = { val chars = password.toCharArray(); password = ""; onSubmit(chars, hint); onDismiss() }) { Text("保存提示") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } })
}
