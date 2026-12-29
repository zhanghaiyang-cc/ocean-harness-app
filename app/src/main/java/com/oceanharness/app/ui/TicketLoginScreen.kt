package com.oceanharness.app.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Build
import android.provider.MediaStore
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.oceanharness.app.data.QrScanState

/** 12306 扫码登录页：二维码由服务器下发，禁止自行生成。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TicketLoginScreen(
    flow: TicketFlowState,
    onRefreshQr: () -> Unit,
    onRebind: () -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val relogin = flow.reloginBatchId.isNotBlank()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (relogin) "重新登录 12306" else "登录 12306") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                if (relogin) {
                    "任务登录态已失效，请重新扫码登录"
                } else {
                    "请使用 12306 App 扫码登录"
                },
                style = MaterialTheme.typography.titleMedium,
            )
            val qr = flow.qr
            if (qr == null) {
                Box(modifier = Modifier.size(220.dp), contentAlignment = Alignment.Center) {
                    if (flow.busy) CircularProgressIndicator() else Text("二维码加载失败")
                }
            } else {
                val bitmap = androidx.compose.runtime.remember(qr.image) {
                    runCatching {
                        val bytes = Base64.decode(qr.image, Base64.DEFAULT)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    }.getOrNull()
                }
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "12306 登录二维码",
                        modifier = Modifier.size(220.dp),
                    )
                } else {
                    Text("二维码解析失败，请刷新")
                }
                OutlinedButton(onClick = {
                    val ok = saveQrToGallery(context, qr.image)
                    android.widget.Toast.makeText(
                        context,
                        if (ok) "已保存到相册" else "保存失败，请重试或检查存储权限",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }) {
                    Text("保存到相册")
                }
            }
            Text(
                when (flow.qrState) {
                    QrScanState.WAITING -> "等待扫码…"
                    QrScanState.SCANNED -> "已扫码，请在手机上确认"
                    QrScanState.CONFIRMED -> "已确认，正在换取登录态…"
                    QrScanState.EXPIRED -> "二维码已过期"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            flow.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onRefreshQr) { Text("刷新二维码") }
                Button(onClick = onClose) { Text("取消") }
            }
            Text(
                if (relogin) {
                    "登录成功后返回任务详情，定时任务无需重建；登录态仅保存在本机。"
                } else {
                    "登录态仅保存在本机；任务结果会回写到对话，方便助手跟进。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    flow.accountMismatch?.let { bound ->
        AlertDialog(
            onDismissRequest = onClose,
            title = { Text("账号不一致") },
            text = {
                Text("任务绑定账号为 $bound，当前扫码登录的是 ${flow.username}。可换绑为当前账号，或放弃本次登录。")
            },
            confirmButton = {
                TextButton(onClick = onRebind) { Text("换绑当前账号") }
            },
            dismissButton = {
                TextButton(onClick = onClose) { Text("放弃") }
            },
        )
    }
}

/** 保存到相册：供同机截图后从 12306 App 相册扫码。 */
private fun saveQrToGallery(context: Context, base64Image: String): Boolean {
    val bytes = runCatching { Base64.decode(base64Image, Base64.DEFAULT) }.getOrNull() ?: return false
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return false
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "12306_qr_${System.currentTimeMillis()}.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        if (Build.VERSION.SDK_INT >= 29) {
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    return runCatching {
        resolver.openOutputStream(uri)?.use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        if (Build.VERSION.SDK_INT >= 29) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        true
    }.getOrDefault(false)
}