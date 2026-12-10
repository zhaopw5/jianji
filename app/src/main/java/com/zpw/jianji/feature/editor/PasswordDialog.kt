package com.zpw.jianji.feature.editor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import com.zpw.jianji.R
import com.zpw.jianji.ui.InfoNote

@Composable
fun PasswordDialog(action: String, onDismiss: () -> Unit, hint: String? = null, onSubmit: (CharArray, CharArray, String) -> Unit) {
    var password by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var repeatNew by remember { mutableStateOf("") }
    var hintText by remember { mutableStateOf("") }
    var confirmed by remember { mutableStateOf(false) }
    var hintVisible by remember { mutableStateOf(false) }
    val title = when(action) { "setup" -> stringResource(R.string.password_title_setup); "encrypt" -> stringResource(R.string.password_title_encrypt); "change" -> stringResource(R.string.password_title_change); "remove" -> stringResource(R.string.password_title_remove); "unlockImage" -> stringResource(R.string.password_title_unlock_image); "rekey" -> stringResource(R.string.password_title_rekey); else -> stringResource(R.string.password_title_unlock) }
    AlertDialog(onDismissRequest = onDismiss, properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn), title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(when(action) {
                "setup" -> stringResource(R.string.password_desc_setup)
                "encrypt", "change" -> stringResource(R.string.password_desc_protect)
                "remove" -> stringResource(R.string.password_desc_remove)
                "unlockImage" -> stringResource(R.string.password_desc_unlock_image)
                "rekey" -> stringResource(R.string.password_desc_rekey)
                else -> stringResource(R.string.password_desc_unlock)
            })
            if ((action == "unlock" || action == "unlockImage") && !hint.isNullOrBlank()) {
                TextButton(onClick = { hintVisible = !hintVisible }) { Text(stringResource(if (hintVisible) R.string.password_hint_hide else R.string.password_hint_show)) }
                if (hintVisible) InfoNote(stringResource(R.string.password_hint_note, hint))
            }
            OutlinedTextField(password, { if(it.length <= 256) password = it }, label = { Text(when(action) { "change" -> stringResource(R.string.password_label_old); "rekey" -> stringResource(R.string.password_label_current); else -> stringResource(R.string.password_label_password) }) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false), visualTransformation = PasswordVisualTransformation(), singleLine = true)
            if(action == "setup" || action == "change") OutlinedTextField(second, { if(it.length <= 256) second = it }, label = { Text(stringResource(if(action == "change") R.string.password_label_new else R.string.password_label_repeat)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false), visualTransformation = PasswordVisualTransformation(), singleLine = true)
            if(action == "change") OutlinedTextField(repeatNew, { if(it.length <= 256) repeatNew = it }, label = { Text(stringResource(R.string.password_label_repeat_new)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false), visualTransformation = PasswordVisualTransformation(), singleLine = true)
            if (action == "setup" || action == "change") {
                OutlinedTextField(hintText, { if (it.length <= 200) hintText = it }, label = { Text(stringResource(R.string.password_label_hint)) }, singleLine = true)
                Text(stringResource(R.string.password_hint_storage), style = MaterialTheme.typography.bodySmall, color = com.zpw.jianji.ui.Muted)
            }
            if(action != "unlock" && action != "unlockImage") Row { Checkbox(confirmed, { confirmed = it }); Text(stringResource(R.string.password_confirm_warning), Modifier.padding(top = 8.dp)) }
        }
    }, confirmButton = { TextButton(enabled = password.isNotEmpty() && (action == "unlock" || action == "unlockImage" || confirmed) &&
        (action != "setup" || (password.length >= 10 && password == second)) && (action != "change" || (second.length >= 10 && second == repeatNew)) &&
        (action != "rekey" || password.length >= 10), onClick = {
            val first = password.toCharArray(); val next = second.toCharArray(); password = ""; second = ""; onSubmit(first, next, hintText); onDismiss()
        }) { Text(stringResource(R.string.password_confirm)) } }, dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } })
}

@Composable
fun PasswordHintDialog(onDismiss: () -> Unit, onSubmit: (CharArray, String) -> Unit) {
    var password by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn), title = { Text(stringResource(R.string.password_set_hint_title)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.password_hint_storage_short))
            OutlinedTextField(password, { if (it.length <= 256) password = it }, label = { Text(stringResource(R.string.password_label_current_password)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false), visualTransformation = PasswordVisualTransformation(), singleLine = true)
            OutlinedTextField(hint, { if (it.length <= 200) hint = it }, label = { Text(stringResource(R.string.password_label_hint_clear)) }, singleLine = true)
            Text(stringResource(R.string.password_hint_applies), style = MaterialTheme.typography.bodySmall, color = com.zpw.jianji.ui.Muted)
        }
    }, confirmButton = { TextButton(enabled = password.isNotEmpty(), onClick = { val chars = password.toCharArray(); password = ""; onSubmit(chars, hint); onDismiss() }) { Text(stringResource(R.string.password_save_hint)) } }, dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } })
}
