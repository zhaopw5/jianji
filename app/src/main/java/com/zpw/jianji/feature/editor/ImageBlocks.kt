package com.zpw.jianji.feature.editor

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun RecordPicture(picture: DocumentBlock.Picture, onRemove: (() -> Unit)? = null, encryptedBytes: ByteArray? = null) {
    val context = LocalContext.current
    val bitmap by produceState<android.graphics.Bitmap?>(null, picture.fileName, encryptedBytes) {
        value = withContext(Dispatchers.IO) { runCatching {
            if(encryptedBytes == null) LocalImages(context).decode(picture.fileName)
            else {
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeByteArray(encryptedBytes, 0, encryptedBytes.size, bounds)
                var sample = 1
                while(maxOf(bounds.outWidth, bounds.outHeight) / sample > 1200) sample *= 2
                android.graphics.BitmapFactory.decodeByteArray(encryptedBytes, 0, encryptedBytes.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
            }
        }.getOrNull() }
    }
    DisposableEffect(bitmap) { val owned = bitmap; onDispose { if(encryptedBytes != null) owned?.recycle() } }
    var preview by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().testTag("image-${picture.id}"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        bitmap?.let { image ->
            Image(image.asImageBitmap(), "记录图片，点击查看大图",
                Modifier.fillMaxWidth().heightIn(max = 360.dp).aspectRatio(image.width.toFloat() / image.height)
                    .clip(RoundedCornerShape(12.dp)).clickable { preview = true }, contentScale = ContentScale.Fit)
        } ?: Text("图片正在加载或暂时无法读取", color = Muted, modifier = Modifier.padding(20.dp))
        if (onRemove != null) TextButton(onClick = { remove = true }, modifier = Modifier.align(Alignment.End)) { Text("移除图片") }
    }
    if (remove) AlertDialog(onDismissRequest = { remove = false }, title = { Text("移除这张图片？") },
        text = { Text("只从当前记录中移除，不会删除相册原图。") },
        confirmButton = { TextButton(onClick = { remove = false; onRemove?.invoke() }) { Text("确认移除") } },
        dismissButton = { TextButton(onClick = { remove = false }) { Text("取消") } })
    if (preview) Dialog(onDismissRequest = { preview = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Paper) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                PageHeader("图片预览", { preview = false })
                Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp), contentAlignment = Alignment.Center) {
                    bitmap?.let { Image(it.asImageBitmap(), "记录图片大图", Modifier.fillMaxWidth().aspectRatio(it.width.toFloat() / it.height), contentScale = ContentScale.Fit) }
                }
            }
        }
    }
}
