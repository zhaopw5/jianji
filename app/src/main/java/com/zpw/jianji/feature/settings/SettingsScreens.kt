package com.zpw.jianji.feature.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.zpw.jianji.R
import com.zpw.jianji.core.settings.AppLanguage
import com.zpw.jianji.core.settings.AppLanguageManager
import com.zpw.jianji.feature.editor.PasswordDialog
import com.zpw.jianji.feature.editor.PasswordHintDialog
import com.zpw.jianji.ui.*
import com.zpw.jianji.feature.editor.RecordState

@Composable
fun SettingsScreen(onBack: () -> Unit, onData: () -> Unit, onPrivacy: () -> Unit) {
    val context = LocalContext.current
    var customThemeOpen by remember { mutableStateOf(false) }
    var language by remember { mutableStateOf(AppLanguageManager.current(context)) }
    Column(Modifier.fillMaxSize()) {
        PageHeader(stringResource(R.string.settings_title), onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text(stringResource(R.string.settings_care), style = MaterialTheme.typography.headlineMedium)
        OutlinedButton(onClick = onData, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.settings_data)) }
        OutlinedButton(onClick = onPrivacy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.settings_privacy)) }
        HorizontalDivider()
        Text(stringResource(R.string.language_title), style = MaterialTheme.typography.titleLarge)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppLanguage.entries.forEach { option ->
                FilterChip(
                    selected = language == option,
                    onClick = {
                        language = option
                        AppLanguageManager.select(context, option)
                        AppLanguageManager.findActivity(context)?.recreate()
                    },
                    label = {
                        Text(when (option) {
                            AppLanguage.SYSTEM -> stringResource(R.string.language_system)
                            AppLanguage.CHINESE -> stringResource(R.string.language_chinese)
                            AppLanguage.ENGLISH -> stringResource(R.string.language_english)
                        })
                    }
                )
            }
        }
        Text("切换语言会重新载入界面；当前仅语言选项和个别资源已翻译，主界面文案将在后续批次完成。", color = Muted, style = MaterialTheme.typography.bodySmall)
        HorizontalDivider()
        Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.settings_theme_hint), color = Muted)
        JianjiThemeChoice.entries.chunked(3).forEach { choices ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                choices.forEach { choice ->
                    val selected = JianjiThemeState.choice == choice
                    val palette = JianjiThemeState.paletteFor(choice)
                    val shape = RoundedCornerShape(12.dp)
                    Column(
                        Modifier.weight(1f).clip(shape).background(palette.paper)
                            .border(if (selected) 2.dp else 1.dp, if (selected) palette.pine else palette.line, shape)
                            .clickable {
                                if (choice == JianjiThemeChoice.CUSTOM) customThemeOpen = true
                                else JianjiThemeState.select(context, choice)
                            }
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (choice == JianjiThemeChoice.CUSTOM) {
                            Box(
                                Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(4.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color(0xFFE57373), Color(0xFFFFB74D), Color(0xFF81C784), Color(0xFF64B5F6), Color(0xFFBA68C8))
                                        )
                                    )
                            )
                            Text(
                                if (selected) "✓ 自定义" else "＋ 自定义",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.ink,
                                maxLines = 1
                            )
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf(palette.pine, palette.mist, palette.line).forEach { color ->
                                    Box(Modifier.size(16.dp).clip(RoundedCornerShape(4.dp)).background(color))
                                }
                            }
                            Text(
                                if (selected) "✓ ${choice.label}" else choice.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.ink,
                                maxLines = 1
                            )
                        }
                    }
                }
                repeat(3 - choices.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        HorizontalDivider()
        Text(stringResource(R.string.settings_color_icons), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.settings_color_icons_hint), color = Muted)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ColorButtonStyle.entries.forEach { style ->
                val selected = ColorButtonStyleState.style == style
                val shape = RoundedCornerShape(12.dp)
                Column(
                    Modifier.weight(1f).clip(shape).background(Mist)
                        .border(if (selected) 2.dp else 1.dp, if (selected) Pine else Line, shape)
                        .clickable { ColorButtonStyleState.select(context, style) }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ColorButtonIcon(style, Modifier.size(28.dp))
                    Text(if (selected) "✓ ${style.label}" else style.label, style = MaterialTheme.typography.bodySmall, color = Ink, maxLines = 1)
                }
            }
        }
        HorizontalDivider()
        Text(stringResource(R.string.settings_about), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.settings_about_hint), color = Muted)
        InfoNote("日记与随手记的文字、图片自动保存到本机。已支持完整 JSON 备份恢复与可读导出；已支持逐条加密；AI 对话历史仍仅本次运行保留。")
    }
    }
    if (customThemeOpen) CustomThemeDialog(
        initial = JianjiThemeState.customAccent,
        onDismiss = { customThemeOpen = false },
        onApply = { color -> JianjiThemeState.selectCustom(context, color); customThemeOpen = false }
    )
}

@Composable
private fun CustomThemeDialog(initial: Color, onDismiss: () -> Unit, onApply: (Color) -> Unit) {
    val hsv0 = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(initial.toArgb(), it) } }
    var hue by remember { mutableStateOf(hsv0[0]) }
    var saturation by remember { mutableStateOf(hsv0[1]) }
    var brightness by remember { mutableStateOf(hsv0[2].coerceAtLeast(0.35f)) }
    fun current() = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, brightness)))
    fun hexOf(color: Color) = String.format(java.util.Locale.US, "#%02X%02X%02X", (color.red * 255).toInt(), (color.green * 255).toInt(), (color.blue * 255).toInt())
    var hexText by remember { mutableStateOf(hexOf(current())) }
    var rText by remember { mutableStateOf((current().red * 255).toInt().toString()) }
    var gText by remember { mutableStateOf((current().green * 255).toInt().toString()) }
    var bText by remember { mutableStateOf((current().blue * 255).toInt().toString()) }
    fun syncTexts() {
        val c = current()
        hexText = hexOf(c)
        rText = (c.red * 255).toInt().toString()
        gText = (c.green * 255).toInt().toString()
        bText = (c.blue * 255).toInt().toString()
    }
    fun applyRgb() {
        val r = rText.toIntOrNull()?.coerceIn(0, 255) ?: return
        val g = gText.toIntOrNull()?.coerceIn(0, 255) ?: return
        val b = bText.toIntOrNull()?.coerceIn(0, 255) ?: return
        val hsv = FloatArray(3)
        android.graphics.Color.RGBToHSV(r, g, b, hsv)
        hue = hsv[0]; saturation = hsv[1]; brightness = hsv[2]
        syncTexts()
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(20.dp), color = Paper, tonalElevation = 4.dp) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("自定义主题颜色", style = MaterialTheme.typography.titleLarge)
                Canvas(
                    Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(14.dp))
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                saturation = (offset.x / size.width).coerceIn(0f, 1f)
                                brightness = (1f - offset.y / size.height).coerceIn(0f, 1f)
                                syncTexts()
                            }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures(onDragStart = { offset ->
                                saturation = (offset.x / size.width).coerceIn(0f, 1f)
                                brightness = (1f - offset.y / size.height).coerceIn(0f, 1f)
                                syncTexts()
                            }, onDrag = { change, _ ->
                                saturation = (change.position.x / size.width).coerceIn(0f, 1f)
                                brightness = (1f - change.position.y / size.height).coerceIn(0f, 1f)
                                syncTexts()
                            })
                        }
                ) {
                    drawRect(Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, 1f))))
                    drawRect(Brush.horizontalGradient(listOf(Color.White, Color.Transparent)))
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                    drawCircle(
                        Color.White,
                        radius = 7.dp.toPx(),
                        center = Offset(saturation * size.width, (1f - brightness) * size.height),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx())
                    )
                }
                Canvas(
                    Modifier.fillMaxWidth().height(24.dp).clip(RoundedCornerShape(12.dp))
                        .pointerInput(Unit) {
                            detectTapGestures { offset -> hue = (offset.x / size.width * 360f).coerceIn(0f, 360f); syncTexts() }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures(onDragStart = { offset -> hue = (offset.x / size.width * 360f).coerceIn(0f, 360f); syncTexts() },
                                onDrag = { change, _ -> hue = (change.position.x / size.width * 360f).coerceIn(0f, 360f); syncTexts() })
                        }
                ) {
                    drawRect(
                        Brush.horizontalGradient(
                            listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)
                        )
                    )
                    drawLine(Color.White, Offset(hue / 360f * size.width, 0f), Offset(hue / 360f * size.width, size.height), 3f)
                }
                OutlinedTextField(
                    value = hexText,
                    onValueChange = { value ->
                        hexText = value.filter { it.isDigit() || it == '#' }.take(7)
                        val parsed = runCatching { android.graphics.Color.parseColor(if (hexText.startsWith("#")) hexText else "#$hexText") }.getOrNull()
                        if (parsed != null) {
                            val hsv = FloatArray(3); android.graphics.Color.colorToHSV(parsed, hsv)
                            hue = hsv[0]; saturation = hsv[1]; brightness = hsv[2]
                            val c = current(); rText = (c.red * 255).toInt().toString(); gText = (c.green * 255).toInt().toString(); bText = (c.blue * 255).toInt().toString()
                        }
                    },
                    label = { Text("HEX") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(Triple("R", rText, { v: String -> rText = v }), Triple("G", gText, { v: String -> gText = v }), Triple("B", bText, { v: String -> bText = v })).forEach { (label, value, set) ->
                        OutlinedTextField(
                            value = value,
                            onValueChange = { set(it.filter { ch -> ch.isDigit() }.take(3)); applyRgb() },
                            label = { Text(label) }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        hue = kotlin.random.Random.nextFloat() * 360f
                        saturation = 0.25f + kotlin.random.Random.nextFloat() * 0.65f
                        brightness = 0.55f + kotlin.random.Random.nextFloat() * 0.4f
                        syncTexts()
                    }, modifier = Modifier.weight(1f)) { Text("随机颜色") }
                    Button(onClick = { onApply(current()) }, modifier = Modifier.weight(1f)) { Text("使用此颜色") }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("取消") }
            }
        }
    }
}

@Composable
fun PrivacyScreen(state: RecordState, onBack: () -> Unit) {
    var action by remember { mutableStateOf<String?>(null) }
    var editingHint by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        PageHeader("隐私与安全", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        InfoNote("日记和随手记可逐条加密，保护标题、正文和图片。先设置密码，再到记录的更多菜单选择加密。")
        OutlinedButton(onClick = { action = "setup" }, enabled = !state.securityBusy && !state.passwordConfigured) { Text(if(state.passwordConfigured) "已设置加密密码" else "设置加密密码") }
        OutlinedButton(onClick = { action = "change" }, enabled = !state.securityBusy && state.passwordConfigured) { Text("修改全部加密记录密码") }
        OutlinedButton(onClick = { editingHint = true }, enabled = !state.securityBusy && state.passwordConfigured) { Text(if (state.passwordHint.isNullOrBlank()) "设置密码提示（可选）" else "修改密码提示") }
        if (state.passwordConfigured) Text("当前提示：" + (state.passwordHint ?: "未设置"), color = Muted, style = MaterialTheme.typography.bodySmall)
        Text("密码提示不是密码找回，不能重置密码；只适用于当前统一密码，其他密码导入的记录不一定适用。提示保存在本机明文元数据中，不纳入记录备份，请勿填写密码或高度敏感信息。", style = MaterialTheme.typography.bodySmall, color = Muted)
        if (state.securityBusy) Text("正在处理加密操作，请稍候…", color = Pine)
        state.securityStatus?.let { InfoNote(it) }
        Text("为私密记录加一道锁", style = MaterialTheme.typography.headlineSmall)
        Text("逐条加密同时保护标题、正文与图片。由你选择需要加锁的记录，不设置全局应用密码。", color = Muted)
        Text("密码无法找回", style = MaterialTheme.typography.titleLarge)
        Text("忘记密码将无法恢复加密记录。请自行妥善保管密码，简记不会提供密码找回入口。", color = Muted)
        Text("由你决定 AI 能读什么", style = MaterialTheme.typography.titleLarge)
        Text("普通日记与随手记将分别授权，发送前说明目的地址与引用来源。加密日记和加密随手记始终排除在 AI 检索之外。当前 AI 仅发送主动输入的聊天，不读取记录。", color = Muted)
        Text("使用边界", style = MaterialTheme.typography.titleLarge)
        Text("普通记录仍是明文，只有主动加密的记录受到保护。旧导出文件不会自动加密。导入的记录需原密码；若导入记录使用其他密码，先打开记录解锁并选择“改用当前统一密码”，再批量改密。解锁记录可单次授权导出明文 TXT，授权一次即失效，导出文件离开应用保护范围后无法收回。", color = Muted)
    }
    }
    action?.let { operation -> PasswordDialog(operation, { action = null }, hint = state.passwordHint) { password, second, hint -> state.securityAction(operation, password, second, hint) } }
    if (editingHint) PasswordHintDialog({ editingHint = false }) { password, hint -> state.setPasswordHint(password, hint) }
}
