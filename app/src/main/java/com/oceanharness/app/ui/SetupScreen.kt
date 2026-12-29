package com.oceanharness.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.oceanharness.app.R
import kotlinx.coroutines.delay

private enum class SetupPage { LOGIN, REGISTER, RESET }

@Composable
fun SetupScreen(
    state: ChatUiState,
    onLogin: (account: String, password: String) -> Unit,
    onRegister: (email: String, code: String, password: String, nickname: String) -> Unit,
    onSendCode: (email: String, scene: String, onResult: (Boolean, String?) -> Unit) -> Unit,
    onResetPassword: (email: String, code: String, newPassword: String) -> Unit,
    onClearMessage: () -> Unit,
    onSubmitDeviceCode: (String) -> Unit = {},
    onResendDeviceCode: () -> Unit = {},
    onTickDeviceCodeCooldown: () -> Unit = {},
    onCancelDeviceCode: () -> Unit = {},
) {
    var page by rememberSaveable { mutableStateOf(SetupPage.LOGIN) }

    state.deviceCode?.let { prompt ->
        DeviceCodeDialog(
            prompt = prompt,
            connecting = state.connecting,
            onSubmit = onSubmitDeviceCode,
            onResend = onResendDeviceCode,
            onTickCooldown = onTickDeviceCodeCooldown,
            onCancel = onCancelDeviceCode,
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.background,
                    )
                )
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (page == SetupPage.LOGIN) {
                Spacer(Modifier.height(28.dp))
                BrandHeader()
                Spacer(Modifier.height(28.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        LoginPage(
                            state = state,
                            onLogin = onLogin,
                            onGoRegister = { page = SetupPage.REGISTER },
                            onGoReset = { page = SetupPage.RESET },
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = {
                        onClearMessage()
                        page = SetupPage.LOGIN
                    }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回登录")
                    }
                    Text(
                        text = if (page == SetupPage.REGISTER) "注册账号" else "找回密码",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
                Spacer(Modifier.height(16.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (page == SetupPage.REGISTER) {
                            RegisterPage(
                                state = state,
                                onRegister = onRegister,
                                onSendCode = onSendCode,
                                onDone = {
                                    onClearMessage()
                                    page = SetupPage.LOGIN
                                },
                            )
                        } else {
                            ResetPasswordPage(
                                state = state,
                                onSendCode = onSendCode,
                                onResetPassword = onResetPassword,
                                onDone = {
                                    onClearMessage()
                                    page = SetupPage.LOGIN
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BrandHeader() {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        shadowElevation = 6.dp,
    ) {
        Box(modifier = Modifier.size(76.dp), contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(R.drawable.ic_boat_mark),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(72.dp),
            )
        }
    }
    Spacer(Modifier.height(18.dp))
    Text(
        text = "Ocean Harness",
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onBackground,
    )
    Spacer(Modifier.height(4.dp))
    Text(
        text = "以海赋智，以缰束流",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SetupMessage(state: ChatUiState) {
    state.setupNotice?.let { message ->
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = message,
                modifier = Modifier.padding(12.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
    state.setupError?.let { message ->
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = message,
                modifier = Modifier.padding(12.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
}

@Composable
private fun LoginPage(
    state: ChatUiState,
    onLogin: (String, String) -> Unit,
    onGoRegister: () -> Unit,
    onGoReset: () -> Unit,
) {
    var account by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = account,
            onValueChange = { account = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("账号") },
            placeholder = { Text("手机号或邮箱") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("密码") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        )
        SetupMessage(state)
        Button(
            onClick = { onLogin(account.trim(), password) },
            modifier = Modifier.fillMaxWidth().height(50.dp),
            enabled = !state.connecting && account.isNotBlank() && password.isNotBlank(),
            shape = MaterialTheme.shapes.medium,
        ) {
            if (state.connecting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.size(10.dp))
                Text("登录中…")
            } else {
                Text("登录")
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(onClick = onGoRegister) {
                Text("注册账号")
            }
            TextButton(onClick = onGoReset) {
                Text("忘记密码")
            }
        }
    }
}

@Composable
private fun RegisterPage(
    state: ChatUiState,
    onRegister: (String, String, String, String) -> Unit,
    onSendCode: (String, String, (Boolean, String?) -> Unit) -> Unit,
    onDone: () -> Unit,
) {
    var email by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    var nickname by rememberSaveable { mutableStateOf("") }
    var cooldown by rememberSaveable { mutableStateOf(0) }
    var codeMessage by rememberSaveable { mutableStateOf("") }
    var localError by rememberSaveable { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "使用邮箱注册，验证码将发送到该邮箱",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = email,
            onValueChange = { email = it; localError = null },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("邮箱") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it; localError = null },
                modifier = Modifier.weight(1f),
                label = { Text("邮箱验证码") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
            )
            TextButton(
                onClick = {
                    onSendCode(email.trim(), "register") { ok, message ->
                        codeMessage = if (ok) "验证码已发送，请查收邮箱" else (message ?: "发送失败")
                        if (ok) cooldown = 60
                    }
                },
                enabled = cooldown == 0 && email.contains("@") && email.isNotBlank(),
            ) {
                Text(if (cooldown > 0) "${cooldown}s" else "获取验证码")
            }
        }
        if (cooldown > 0) {
            LaunchedEffect(cooldown) {
                delay(1000)
                if (cooldown > 0) cooldown -= 1
            }
        }
        if (codeMessage.isNotBlank()) {
            Text(codeMessage, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        OutlinedTextField(
            value = password,
            onValueChange = { password = it; localError = null },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("密码（8-64位，含字母和数字）") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
        )
        OutlinedTextField(
            value = confirmPassword,
            onValueChange = { confirmPassword = it; localError = null },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("确认密码") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            isError = confirmPassword.isNotEmpty() && confirmPassword != password,
            supportingText = if (confirmPassword.isNotEmpty() && confirmPassword != password) {
                { Text("两次输入的密码不一致") }
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
        )
        OutlinedTextField(
            value = nickname,
            onValueChange = { nickname = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("昵称（选填，默认取邮箱前缀）") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        )
        localError?.let { message ->
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = message,
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
        SetupMessage(state)
        Button(
            onClick = {
                when {
                    password != confirmPassword -> localError = "两次输入的密码不一致"
                    else -> {
                        localError = null
                        onRegister(email.trim(), code.trim(), password, nickname.trim())
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().height(50.dp),
            enabled = !state.connecting && email.isNotBlank() && code.isNotBlank() &&
                password.isNotBlank() && confirmPassword.isNotBlank(),
            shape = MaterialTheme.shapes.medium,
        ) {
            if (state.connecting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.size(10.dp))
                Text("注册中…")
            } else {
                Text("注册并登录")
            }
        }
        TextButton(
            onClick = onDone,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        ) {
            Text("已有账号？返回登录")
        }
    }
}

@Composable
private fun ResetPasswordPage(
    state: ChatUiState,
    onSendCode: (String, String, (Boolean, String?) -> Unit) -> Unit,
    onResetPassword: (String, String, String) -> Unit,
    onDone: () -> Unit,
) {
    var email by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    var cooldown by rememberSaveable { mutableStateOf(0) }
    var codeMessage by rememberSaveable { mutableStateOf("") }
    var localError by rememberSaveable { mutableStateOf<String?>(null) }
    val done = state.setupNotice != null && !state.connecting

    if (done) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "密码已重置，请返回登录页使用新密码登录。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Button(
                onClick = onDone,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = MaterialTheme.shapes.medium,
            ) {
                Text("返回登录")
            }
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "通过注册邮箱验证码重置密码",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = email,
            onValueChange = { email = it; localError = null },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("注册邮箱") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it; localError = null },
                modifier = Modifier.weight(1f),
                label = { Text("邮箱验证码") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
            )
            TextButton(
                onClick = {
                    onSendCode(email.trim(), "reset_password") { ok, message ->
                        codeMessage = if (ok) "如该邮箱已注册，验证码将发送到邮箱" else (message ?: "发送失败")
                        if (ok) cooldown = 60
                    }
                },
                enabled = cooldown == 0 && email.contains("@") && email.isNotBlank(),
            ) {
                Text(if (cooldown > 0) "${cooldown}s" else "获取验证码")
            }
        }
        if (cooldown > 0) {
            LaunchedEffect(cooldown) {
                delay(1000)
                if (cooldown > 0) cooldown -= 1
            }
        }
        if (codeMessage.isNotBlank()) {
            Text(codeMessage, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        OutlinedTextField(
            value = password,
            onValueChange = { password = it; localError = null },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("新密码（8-64位，含字母和数字）") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
        )
        OutlinedTextField(
            value = confirmPassword,
            onValueChange = { confirmPassword = it; localError = null },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("确认新密码") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            isError = confirmPassword.isNotEmpty() && confirmPassword != password,
            supportingText = if (confirmPassword.isNotEmpty() && confirmPassword != password) {
                { Text("两次输入的密码不一致") }
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        )
        localError?.let { message ->
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = message,
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
        SetupMessage(state)
        Button(
            onClick = {
                if (password != confirmPassword) {
                    localError = "两次输入的密码不一致"
                } else {
                    localError = null
                    onResetPassword(email.trim(), code.trim(), password)
                }
            },
            modifier = Modifier.fillMaxWidth().height(50.dp),
            enabled = !state.connecting && email.isNotBlank() && code.isNotBlank() &&
                password.isNotBlank() && confirmPassword.isNotBlank(),
            shape = MaterialTheme.shapes.medium,
        ) {
            if (state.connecting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.size(10.dp))
                Text("提交中…")
            } else {
                Text("重置密码")
            }
        }
        TextButton(
            onClick = onDone,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        ) {
            Text("返回登录")
        }
    }
}

/** 新设备登录：输入发送到账号邮箱的验证码。 */
@Composable
private fun DeviceCodeDialog(
    prompt: DeviceCodeUi,
    connecting: Boolean,
    onSubmit: (String) -> Unit,
    onResend: () -> Unit,
    onTickCooldown: () -> Unit,
    onCancel: () -> Unit,
) {
    var code by rememberSaveable { mutableStateOf("") }
    if (prompt.cooldownSeconds > 0) {
        LaunchedEffect(prompt.cooldownSeconds) {
            delay(1000)
            onTickCooldown()
        }
    }
    AlertDialog(
        onDismissRequest = { if (!connecting) onCancel() },
        title = { Text("新设备登录验证") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (prompt.emailHint.isNotBlank()) {
                        "这是一台新设备，验证码已发送至 ${prompt.emailHint}，请输入邮箱验证码完成设备入网。"
                    } else {
                        "这是一台新设备，验证码已发送至账号绑定邮箱，请输入邮箱验证码完成设备入网。"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.trim() },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("邮箱验证码") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                )
                prompt.error?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                TextButton(
                    onClick = onResend,
                    enabled = !connecting && !prompt.resending && prompt.cooldownSeconds <= 0,
                ) {
                    Text(
                        when {
                            prompt.resending -> "发送中…"
                            prompt.cooldownSeconds > 0 -> "${prompt.cooldownSeconds}s 后可重新发送"
                            else -> "重新发送验证码"
                        }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSubmit(code.trim()) },
                enabled = !connecting && code.isNotBlank(),
            ) {
                Text(if (connecting) "验证中…" else "验证并登录")
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, enabled = !connecting) {
                Text("取消")
            }
        },
    )
}
