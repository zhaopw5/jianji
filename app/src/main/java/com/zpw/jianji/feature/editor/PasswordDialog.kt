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

@Composable
fun PasswordDialog(action: String, onDismiss: () -> Unit, onSubmit: (CharArray, CharArray) -> Unit) {
    var password by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var repeatNew by remember { mutableStateOf("") }
    var confirmed by remember { mutableStateOf(false) }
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
            OutlinedTextField(password, { if(it.length <= 256) password = it }, label = { Text(when(action) { "change" -> "旧密码"; "rekey" -> "当前统一密码"; else -> "密码" }) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false), visualTransformation = PasswordVisualTransformation(), singleLine = true)
            if(action == "setup" || action == "change") OutlinedTextField(second, { if(it.length <= 256) second = it }, label = { Text(if(action == "change") "新密码（至少10个字符）" else "再次输入密码") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false), visualTransformation = PasswordVisualTransformation(), singleLine = true)
            if(action == "change") OutlinedTextField(repeatNew, { if(it.length <= 256) repeatNew = it }, label = { Text("再次输入新密码") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false), visualTransformation = PasswordVisualTransformation(), singleLine = true)
            if(action != "unlock" && action != "unlockImage") Row { Checkbox(confirmed, { confirmed = it }); Text("我已理解密码无法找回及上述操作后果。", Modifier.padding(top = 8.dp)) }
        }
    }, confirmButton = { TextButton(enabled = password.isNotEmpty() && (action == "unlock" || action == "unlockImage" || confirmed) &&
        (action != "setup" || (password.length >= 10 && password == second)) && (action != "change" || (second.length >= 10 && second == repeatNew)) &&
        (action != "rekey" || password.length >= 10), onClick = {
            val first = password.toCharArray(); val next = second.toCharArray(); password = ""; second = ""; onSubmit(first, next); onDismiss()
        }) { Text("确认") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } })
}
