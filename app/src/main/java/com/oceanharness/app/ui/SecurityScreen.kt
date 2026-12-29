package com.oceanharness.app.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

/** 安全管理：账号信息展示、修改密码、绑定手机号占位。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecurityScreen(
    state: ChatUiState,
    onBack: () -> Unit,
    onChangePassword: (oldPassword: String, newPassword: String, onDone: (Boolean, String?) -> Unit) -> Unit,
    onSendCancelCode: (onResult: (Boolean, String?) -> Unit) -> Unit,
    onCancelAccount: (code: String, onDone: (Boolean, String?) -> Unit) -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var oldPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showCancelConfirm by remember { mutableStateOf(false) }
    var showCancelCode by remember { mutableStateOf(false) }
    var cancelCode by remember { mutableStateOf("") }
    var cancelSendingCode by remember { mutableStateOf(false) }
    var cancelSubmitting by remember { mutableStateOf(false) }
    var cancelError by remember { mutableStateOf<String?>(null) }
    var cancelHint by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("安全管理") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (!state.isAccount) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) {
                    Text(
                        text = "当前通过 API Key 连接，账号安全管理仅在使用账号登录后可用。",
                        modifier = Modifier.padding(14.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                return@Column
            }

            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("账号信息", style = MaterialTheme.typography.titleMedium)
                    InfoRow("昵称", state.nickname.ifBlank { "-" })
                    InfoRow("邮箱", state.userEmail.ifBlank { "未绑定" })
                    InfoRow("手机号", state.userPhone.ifBlank { "未绑定" })
                    InfoRow("用户 ID", state.userId)
                    androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    androidx.compose.foundation.layout.Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = {
                                Toast.makeText(context, "绑定手机号即将上线", Toast.LENGTH_SHORT).show()
                            })
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("绑定手机号", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "敬请期待",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("修改密码", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = oldPassword,
                        onValueChange = { oldPassword = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("当前密码") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    OutlinedTextField(
                        value = newPassword,
                        onValueChange = { newPassword = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("新密码（8-64位，含字母和数字）") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("确认新密码") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    error?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    }
                    Button(
                        onClick = {
                            if (newPassword != confirmPassword) {
                                error = "两次输入的新密码不一致"
                                return@Button
                            }
                            submitting = true
                            error = null
                            onChangePassword(oldPassword, newPassword) { ok, message ->
                                submitting = false
                                if (!ok) error = message ?: "修改失败"
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        enabled = !submitting && oldPassword.isNotBlank() && newPassword.isNotBlank() && confirmPassword.isNotBlank(),
                    ) {
                        if (submitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.height(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        } else {
                            Text("修改密码")
                        }
                    }
                    Text(
                        text = "修改成功后将退出当前登录，需要使用新密码重新登录。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("注销账号", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "注销后当前账号数据将被永久删除!!",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = { showCancelConfirm = true },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                    ) {
                        Text("注销账号")
                    }
                }
            }
        }
    }

    if (showCancelConfirm) {
        AlertDialog(
            onDismissRequest = { showCancelConfirm = false },
            title = { Text("注销账号") },
            text = {
                Text("注销后当前账号数据将被永久删除!!")
            },
            confirmButton = {
                TextButton(onClick = {
                    showCancelConfirm = false
                    showCancelCode = true
                    cancelCode = ""
                    cancelError = null
                    cancelHint = null
                }) {
                    Text("我已知晓，继续注销", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCancelConfirm = false }) { Text("取消") }
            },
        )
    }

    if (showCancelCode) {
        AlertDialog(
            onDismissRequest = { if (!cancelSubmitting) showCancelCode = false },
            title = { Text("确认注销") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "请输入发送至 ${state.userEmail.ifBlank { "当前账号邮箱" }} 的验证码以确认注销。",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedTextField(
                        value = cancelCode,
                        onValueChange = { cancelCode = it.trim() },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("邮箱验证码") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done,
                        ),
                    )
                    cancelHint?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    cancelError?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(
                        onClick = {
                            cancelSendingCode = true
                            cancelError = null
                            onSendCancelCode { ok, message ->
                                cancelSendingCode = false
                                if (ok) {
                                    cancelHint = "验证码已发送，请查收邮箱"
                                } else {
                                    cancelError = message ?: "发送失败"
                                }
                            }
                        },
                        enabled = !cancelSendingCode && state.userEmail.isNotBlank(),
                    ) {
                        Text(if (cancelSendingCode) "发送中…" else "获取验证码")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        cancelSubmitting = true
                        cancelError = null
                        onCancelAccount(cancelCode) { ok, message ->
                            cancelSubmitting = false
                            if (!ok) cancelError = message ?: "注销失败" else showCancelCode = false
                        }
                    },
                    enabled = !cancelSubmitting && cancelCode.isNotBlank(),
                ) {
                    Text(if (cancelSubmitting) "注销中…" else "确认注销", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCancelCode = false }, enabled = !cancelSubmitting) { Text("取消") }
            },
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    androidx.compose.foundation.layout.Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
