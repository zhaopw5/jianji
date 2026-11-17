package com.zpw.jianji.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Shared appearance; platform menu focus, dismissal and accessibility remain intact. */
@Composable
fun QuietMenu(expanded: Boolean, onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    DropdownMenu(
        expanded = expanded, onDismissRequest = onDismissRequest,
        modifier = Modifier.width((136 * LocalDensity.current.fontScale.coerceAtLeast(1f)).dp),
        shape = RoundedCornerShape(14.dp), containerColor = Paper,
        tonalElevation = 0.dp, shadowElevation = 0.dp,
        border = BorderStroke(1.dp, Line), content = content
    )
}

@Composable
fun QuietMenuItem(text: @Composable () -> Unit, onClick: () -> Unit, destructive: Boolean = false) {
    DropdownMenuItem(
        text = { ProvideTextStyle(MaterialTheme.typography.bodyLarge, content = text) },
        onClick = onClick,
        colors = MenuDefaults.itemColors(textColor = if (destructive) MaterialTheme.colorScheme.error else Ink),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
    )
}
