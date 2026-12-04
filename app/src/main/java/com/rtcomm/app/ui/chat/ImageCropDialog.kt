package com.rtcomm.app.ui.chat

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.rtcomm.app.data.FileTransfer
import com.rtcomm.app.ui.common.AppAlertDialog
import com.rtcomm.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 发送前图片处理：预览 + 比例选择 + 居中裁剪。
 *
 * 选「原图」直接发送原 Uri；选比例则按 [ratio] 中心裁剪后发送。
 * 只对单张图片生效（多选/视频/文件走原来的直接发送路径）。
 */
@Composable
internal fun ImageCropDialog(
    uri: Uri,
    onDismiss: () -> Unit,
    onSend: (Uri) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var aspect by remember { mutableStateOf(0f) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }

    AppAlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("发送图片") },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().heightIn(max = 320.dp), contentAlignment = Alignment.Center) {
                    AsyncImage(
                        model = uri,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (aspect > 0f) Modifier.aspectRatio(aspect) else Modifier)
                            .clip(RoundedCornerShape(Space.sm)),
                    )
                }
                Spacer(Modifier.height(Space.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0f to "原图", 1f to "1:1", 4f / 3f to "4:3", 16f / 9f to "16:9").forEach { (r, label) ->
                        FilterChip(
                            selected = aspect == r,
                            onClick = { aspect = r; err = null },
                            label = { Text(label) },
                        )
                    }
                }
                err?.let {
                    Spacer(Modifier.height(Space.xs))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(Space.xs))
                Text(
                    "裁剪为居中裁切；也可以直接发送原图。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    if (aspect <= 0f) {
                        onSend(uri)
                        onDismiss()
                        return@TextButton
                    }
                    busy = true
                    scope.launch {
                        val out = withContext(Dispatchers.IO) {
                            FileTransfer.cropCenterToAspect(context, uri, aspect)
                        }
                        busy = false
                        if (out != null) {
                            onSend(out)
                            onDismiss()
                        } else {
                            err = "裁剪失败，请重试或直接发送原图"
                        }
                    }
                },
            ) { Text(if (busy) "处理中…" else if (aspect <= 0f) "原图发送" else "裁剪并发送") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") } },
    )
}
