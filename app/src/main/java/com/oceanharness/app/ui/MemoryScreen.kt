package com.oceanharness.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.oceanharness.app.data.MemoryInfoItemDto
import com.oceanharness.app.data.UserMemoryDto
import com.oceanharness.app.data.VaultTokens
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** 记忆：Key 二次确认 + 本机 4 位 PIN + 用户基础信息/画像展示。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryScreen(
    state: ChatUiState,
    onBack: () -> Unit,
    onVerifyKey: (String) -> Boolean,
    onUnlock: (String) -> Unit,
    onForgotPin: () -> Unit,
    onSkipSetPin: () -> Unit,
    onRequestSetPin: () -> Unit,
    onRequestRemovePin: () -> Unit,
    onRemovePin: () -> Unit,
    onSubmitPin: (String) -> Boolean,
    onDismissPinEditor: () -> Unit,
    onRetry: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val memory = state.memory
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("记忆") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding(),
            contentAlignment = Alignment.Center,
        ) {
            when (memory.stage) {
                MemoryStage.KEY -> MemoryKeyPanel(onVerify = onVerifyKey, accountMode = state.isAccount)
                MemoryStage.PIN -> MemoryPinPanel(memory = memory, onUnlock = onUnlock, onForgot = onForgotPin)
                MemoryStage.CONTENT -> MemoryContent(
                    memory = memory,
                    onRetry = onRetry,
                    onRequestSetPin = onRequestSetPin,
                )
            }
        }
    }

    if (memory.askSetPin) {
        AskSetPinDialog(onConfirm = onRequestSetPin, onSkip = onSkipSetPin)
    }

    when (memory.pinEditor) {
        MemoryPinEditor.SET -> PinEditorDialog(
            pinSet = memory.pinSet,
            onSubmit = onSubmitPin,
            onDismiss = onDismissPinEditor,
            onRemove = onRequestRemovePin,
        )
        MemoryPinEditor.REMOVE -> RemovePinConfirmDialog(
            onConfirm = onRemovePin,
            onDismiss = onDismissPinEditor,
        )
        MemoryPinEditor.NONE -> Unit
    }
}

@Composable
private fun MemoryKeyPanel(onVerify: (String) -> Boolean, accountMode: Boolean) {
    var key by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf(false) }
    val submit = {
        if (onVerify(key)) {
            key = ""
            wrong = false
        } else {
            wrong = true
        }
    }
    Column(
        modifier = Modifier
            .widthIn(max = 360.dp)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Rounded.Key,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(40.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(if (accountMode) "验证账号" else "验证 API Key", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(20.dp))
        OutlinedTextField(
            value = key,
            onValueChange = {
                key = it
                wrong = false
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(if (accountMode) "账号邮箱" else "API Key") },
            placeholder = { Text(if (accountMode) "注册时使用的邮箱" else "oh_...") },
            visualTransformation = if (showKey) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            trailingIcon = {
                IconButton(onClick = { showKey = !showKey }) {
                    Icon(
                        imageVector = if (showKey) {
                            Icons.Rounded.VisibilityOff
                        } else {
                            Icons.Rounded.Visibility
                        },
                        contentDescription = if (showKey) "隐藏 Key" else "显示 Key",
                    )
                }
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = if (accountMode) KeyboardType.Email else KeyboardType.Password,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            isError = wrong,
        )
        if (wrong) {
            Text(
                text = if (accountMode) "邮箱与当前账号不一致" else "API Key 与当前账户不一致",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
            )
        }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = submit,
            enabled = key.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Text("验证")
        }
    }
}

@Composable
private fun MemoryPinPanel(
    memory: MemoryUi,
    onUnlock: (String) -> Unit,
    onForgot: () -> Unit,
) {
    var digits by remember { mutableStateOf("") }
    val verifying = memory.pinVerifying
    val error = memory.pinError
    LaunchedEffect(error) {
        if (error) digits = ""
    }
    val push: (Char) -> Unit = { digit ->
        if (!verifying && digits.length < 4) {
            val next = digits + digit
            digits = next
            if (next.length == 4) onUnlock(next)
        }
    }
    Column(
        modifier = Modifier
            .widthIn(max = 360.dp)
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Rounded.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(40.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text("输入密码", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(20.dp))
        PinDots(count = digits.length, error = error && digits.isEmpty())
        Spacer(Modifier.height(8.dp))
        Text(
            text = when {
                verifying -> "校验中…"
                error && digits.isEmpty() -> "密码错误"
                else -> " "
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (error && digits.isEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            PinKeypad(
                enabled = !verifying,
                onDigit = push,
                onDelete = {
                    if (!verifying) digits = digits.dropLast(1)
                },
            )
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onForgot, enabled = !verifying) {
            Text(
                text = "忘记密码",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MemoryContent(
    memory: MemoryUi,
    onRetry: () -> Unit,
    onRequestSetPin: () -> Unit,
) {
    val data = memory.data
    val empty = data == null ||
        (data.basicInfo.isEmpty() && data.profileItems.isEmpty() && data.profileText.isBlank())
    when {
        memory.loading -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(Modifier.height(12.dp))
            Text(
                text = "正在加载…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        memory.error != null -> MemoryMessage(
            text = memory.error,
            actionLabel = "重试",
            onAction = onRetry,
        )
        empty -> MemoryEmpty()
        else -> Column(modifier = Modifier.fillMaxSize()) {
            val rows = data!!.basicInfo
            val profile = profileLines(data)
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (rows.isNotEmpty()) {
                    item { BasicInfoCard(rows, memory.masks) }
                }
                if (profile.isNotEmpty()) {
                    item { ProfileCard(profile, memory.masks) }
                }
            }
            OutlinedButton(
                onClick = onRequestSetPin,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(48.dp),
            ) {
                Text(if (memory.pinSet) "修改密码" else "设置密码")
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun MemoryMessage(
    text: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Column(
        modifier = Modifier.padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onAction) {
            Text(actionLabel)
        }
    }
}

@Composable
private fun MemoryEmpty() {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
            imageVector = Icons.Rounded.Psychology,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(44.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "暂无记忆",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BasicInfoCard(items: List<MemoryInfoItemDto>, masks: Map<String, String>) {
    SectionCard {
        Text(
            text = "基础信息",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        )
        items.forEachIndexed { index, item ->
            if (index > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.widthIn(min = 72.dp),
                )
                Text(
                    text = VaultTokens.maskText(item.value.asDisplayText(), masks),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun ProfileCard(lines: List<String>, masks: Map<String, String>) {
    SectionCard {
        Text(
            text = "用户画像",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        )
        lines.forEachIndexed { index, line ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "${index + 1}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.widthIn(min = 24.dp),
                )
                Text(
                    text = VaultTokens.maskText(line, masks),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun SectionCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(content = content)
    }
}

@Composable
private fun AskSetPinDialog(
    onConfirm: () -> Unit,
    onSkip: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onSkip,
        title = { Text("设置 4 位数字密码？") },
        text = { Text("仅保存在本机") },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("设置")
            }
        },
        dismissButton = {
            TextButton(onClick = onSkip) {
                Text("暂不设置")
            }
        },
    )
}

@Composable
private fun PinEditorDialog(
    pinSet: Boolean,
    onSubmit: (String) -> Boolean,
    onDismiss: () -> Unit,
    onRemove: () -> Unit,
) {
    var first by remember { mutableStateOf("") }
    var digits by remember { mutableStateOf("") }
    var confirming by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val push: (Char) -> Unit = { digit ->
        if (digits.length < 4) {
            val next = digits + digit
            error = null
            if (next.length < 4) {
                digits = next
            } else if (!confirming) {
                first = next
                digits = ""
                confirming = true
            } else if (next == first) {
                if (!onSubmit(next)) {
                    first = ""
                    digits = ""
                    confirming = false
                    error = "保存失败，请重试"
                }
            } else {
                first = ""
                digits = ""
                confirming = false
                error = "两次输入不一致"
            }
        }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = if (pinSet) "修改密码" else "设置密码",
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (confirming) "再次输入密码" else "输入 4 位数字密码",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(20.dp))
                PinDots(count = digits.length, error = error != null)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = error ?: " ",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (error != null) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Spacer(Modifier.height(16.dp))
                PinKeypad(
                    enabled = true,
                    onDigit = push,
                    onDelete = {
                        digits = digits.dropLast(1)
                        error = null
                    },
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (pinSet) {
                        TextButton(onClick = onRemove) {
                            Text("取消密码", color = MaterialTheme.colorScheme.error)
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    TextButton(onClick = onDismiss) {
                        Text(if (pinSet) "取消" else "暂不设置")
                    }
                }
            }
        }
    }
}

@Composable
private fun RemovePinConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("取消密码") },
        text = { Text("取消后进入记忆不再需要密码") },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("取消密码", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("再想想")
            }
        },
    )
}

private fun JsonElement?.asDisplayText(): String = when (this) {
    null -> ""
    is JsonPrimitive -> contentOrNull.orEmpty()
    is JsonArray -> joinToString("、") { element -> element.asDisplayText() }
    else -> toString()
}

private fun profileLines(data: UserMemoryDto): List<String> {
    if (data.profileItems.isNotEmpty()) {
        return data.profileItems
            .map { it.content.trim() }
            .filter { it.isNotBlank() }
    }
    return data.profileText.lineSequence()
        .map { it.trim().replace(PROFILE_NUMBER_PREFIX, "") }
        .filter { it.isNotBlank() }
        .toList()
}

private val PROFILE_NUMBER_PREFIX = Regex("^\\d+[.、)]\\s*")