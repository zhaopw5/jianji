package com.zpw.jianji.feature.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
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
    var favoriteDialogOpen by remember { mutableStateOf(false) }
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
        Text(stringResource(R.string.language_hint), color = Muted, style = MaterialTheme.typography.bodySmall)
        HorizontalDivider()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            FilterChip(
                selected = JianjiThemeState.isNight,
                onClick = { JianjiThemeState.toggleMode(context) },
                label = { Text(stringResource(if (JianjiThemeState.isNight) R.string.theme_mode_night else R.string.theme_mode_day)) }
            )
        }
        Text(stringResource(R.string.settings_theme_hint), color = Muted)
        JianjiThemeChoice.entries.chunked(3).forEach { choices ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                choices.forEach { choice ->
                    val selected = JianjiThemeState.choice == choice
                    val palette = JianjiThemeState.dayPaletteFor(choice)
                    val shape = RoundedCornerShape(12.dp)
                    val rainbow = Brush.horizontalGradient(
                        listOf(Color(0xFFE57373), Color(0xFFFFB74D), Color(0xFF81C784), Color(0xFF64B5F6), Color(0xFFBA68C8))
                    )
                    val cardBorder = when {
                        choice == JianjiThemeChoice.CUSTOM ->
                            BorderStroke(if (selected) 2.dp else 1.dp, rainbow)
                        choice == JianjiThemeChoice.FAVORITES ->
                            BorderStroke(if (selected) 2.dp else 1.dp, if (selected) palette.ink else palette.line)
                        else -> BorderStroke(if (selected) 2.dp else 1.dp, if (selected) palette.pine else palette.line)
                    }
                    Column(
                        Modifier.weight(1f).clip(shape).background(palette.paper)
                            .border(cardBorder, shape)
                            .clickable {
                                when (choice) {
                                    JianjiThemeChoice.CUSTOM -> customThemeOpen = true
                                    JianjiThemeChoice.FAVORITES ->
                                        if (JianjiThemeState.favorites.isEmpty()) customThemeOpen = true else favoriteDialogOpen = true
                                    else -> JianjiThemeState.select(context, choice)
                                }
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
                                if (selected) "✓ " + stringResource(R.string.custom_theme_custom) else "＋ " + stringResource(R.string.custom_theme_custom),
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.ink,
                                maxLines = 1
                            )
                        } else {
                            if (choice == JianjiThemeChoice.FAVORITES && JianjiThemeState.favorites.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    JianjiThemeState.favorites.take(3).forEach { color ->
                                        Box(Modifier.size(16.dp).clip(RoundedCornerShape(4.dp)).background(color))
                                    }
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    listOf(palette.pine, palette.mist, palette.line).forEach { color ->
                                        Box(Modifier.size(16.dp).clip(RoundedCornerShape(4.dp)).background(color))
                                    }
                                }
                            }
                            val themeLabel = when (choice) {
                                JianjiThemeChoice.BLACK -> stringResource(R.string.theme_black)
                                JianjiThemeChoice.NEUTRAL -> stringResource(R.string.theme_neutral)
                                JianjiThemeChoice.PINE -> stringResource(R.string.theme_pine)
                                JianjiThemeChoice.WARM -> stringResource(R.string.theme_warm)
                                JianjiThemeChoice.FAVORITES -> stringResource(R.string.theme_favorites)
                                JianjiThemeChoice.CUSTOM -> stringResource(R.string.custom_theme_custom)
                            }
                            Text(
                                if (selected) "✓ $themeLabel" else themeLabel,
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
                    Text(if (selected) "✓ ${when(style) { ColorButtonStyle.WHEEL -> stringResource(R.string.style_wheel); ColorButtonStyle.BAR -> stringResource(R.string.style_bar); ColorButtonStyle.DOTS -> stringResource(R.string.style_dots) }}" else when(style) { ColorButtonStyle.WHEEL -> stringResource(R.string.style_wheel); ColorButtonStyle.BAR -> stringResource(R.string.style_bar); ColorButtonStyle.DOTS -> stringResource(R.string.style_dots) }, style = MaterialTheme.typography.bodySmall, color = Ink, maxLines = 1)
                }
            }
        }
        HorizontalDivider()
        Text(stringResource(R.string.settings_about), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.settings_about_hint), color = Muted)
        InfoNote(stringResource(R.string.settings_about_text))
    }
    }
    if (customThemeOpen) ColorPickerDialog(
        title = stringResource(R.string.custom_theme_title),
        initial = JianjiThemeState.customAccent,
        onDismiss = { customThemeOpen = false },
        onApply = { color -> JianjiThemeState.selectCustom(context, color); customThemeOpen = false },
        onFavorite = { color -> JianjiThemeState.addFavorite(context, color) }
    )
    if (favoriteDialogOpen) AlertDialog(
        onDismissRequest = { favoriteDialogOpen = false },
        title = { Text(stringResource(R.string.favorite_colors_title)) },
        text = {
            if (JianjiThemeState.favorites.isEmpty()) {
                Text(stringResource(R.string.favorite_colors_empty), color = Muted)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.favorite_colors_hint), color = Muted, style = MaterialTheme.typography.bodySmall)
                    Column(
                        Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        JianjiThemeState.favorites.forEach { color ->
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier.size(40.dp).clip(RoundedCornerShape(9.dp))
                                        .background(color).border(1.dp, Line, RoundedCornerShape(9.dp))
                                        .clickable {
                                            JianjiThemeState.selectFavorite(context, color)
                                            favoriteDialogOpen = false
                                        }
                                )
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = { JianjiThemeState.removeFavorite(context, color) }) {
                                    Text(stringResource(R.string.favorite_remove))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { favoriteDialogOpen = false }) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}

@Composable
fun ColorPickerDialog(title: String, initial: Color, onDismiss: () -> Unit, onApply: (Color) -> Unit, onFavorite: ((Color) -> Unit)? = null) {
    var favoriteNotice by remember { mutableStateOf(false) }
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
                Text(title, style = MaterialTheme.typography.titleLarge)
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
                    }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.custom_theme_random)) }
                    Button(onClick = { onApply(current()) }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.custom_theme_apply)) }
                }
                if (onFavorite != null) {
                    OutlinedButton(onClick = {
                        onFavorite(current())
                        favoriteNotice = true
                    }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.custom_theme_favorite)) }
                    if (favoriteNotice) {
                        Text(stringResource(R.string.custom_theme_favorited), color = Pine, style = MaterialTheme.typography.bodySmall)
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.common_cancel)) }
            }
        }
    }
}

@Composable
fun PrivacyScreen(state: RecordState, onBack: () -> Unit) {
    var action by remember { mutableStateOf<String?>(null) }
    var editingHint by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        PageHeader(stringResource(R.string.settings_privacy), onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        InfoNote(stringResource(R.string.privacy_intro))
        OutlinedButton(onClick = { action = "setup" }, enabled = !state.securityBusy && !state.passwordConfigured) { Text(stringResource(if(state.passwordConfigured) R.string.privacy_password_set else R.string.privacy_set_password)) }
        OutlinedButton(onClick = { action = "change" }, enabled = !state.securityBusy && state.passwordConfigured) { Text(stringResource(R.string.privacy_change_all)) }
        OutlinedButton(onClick = { editingHint = true }, enabled = !state.securityBusy && state.passwordConfigured) { Text(stringResource(if (state.passwordHint.isNullOrBlank()) R.string.privacy_set_hint else R.string.privacy_change_hint)) }
        if (state.passwordConfigured) Text(stringResource(R.string.privacy_current_hint) + (state.passwordHint ?: stringResource(R.string.privacy_no_hint)), color = Muted, style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.privacy_hint_warning), style = MaterialTheme.typography.bodySmall, color = Muted)
        if (state.securityBusy) Text(stringResource(R.string.privacy_busy), color = Pine)
        state.securityStatus?.let { InfoNote(it) }
        Text(stringResource(R.string.privacy_lock_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.privacy_lock_text), color = Muted)
        Text(stringResource(R.string.privacy_no_recovery_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.privacy_no_recovery_text), color = Muted)
        Text(stringResource(R.string.privacy_ai_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.privacy_ai_text), color = Muted)
        Text(stringResource(R.string.privacy_boundary_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.privacy_boundary_text), color = Muted)
    }
    }
    action?.let { operation -> PasswordDialog(operation, { action = null }, hint = state.passwordHint) { password, second, hint -> state.securityAction(operation, password, second, hint) } }
    if (editingHint) PasswordHintDialog({ editingHint = false }) { password, hint -> state.setPasswordHint(password, hint) }
}
