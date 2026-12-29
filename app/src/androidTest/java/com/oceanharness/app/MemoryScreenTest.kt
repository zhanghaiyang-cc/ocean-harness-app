package com.oceanharness.app

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.oceanharness.app.data.MemoryInfoItemDto
import com.oceanharness.app.data.MemoryProfileItemDto
import com.oceanharness.app.data.SecureStore
import com.oceanharness.app.data.UserMemoryDto
import com.oceanharness.app.ui.ChatUiState
import com.oceanharness.app.ui.MemoryPinEditor
import com.oceanharness.app.ui.MemoryStage
import com.oceanharness.app.ui.MemoryUi
import com.oceanharness.app.ui.MemoryScreen
import com.oceanharness.app.ui.theme.OceanHarnessTheme
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MemoryScreenTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun localPinRoundTrip() {
        val store = SecureStore(ApplicationProvider.getApplicationContext<Context>())
        val userId = "ohapp_test_pin_${System.nanoTime()}"
        assertTrue(SecureStore.isValidMemoryPin("0123"))
        assertFalse(SecureStore.isValidMemoryPin("123"))
        assertFalse(SecureStore.isValidMemoryPin("12a4"))

        assertTrue(store.setMemoryPin(userId, "1234"))
        assertTrue(store.hasMemoryPin(userId))
        assertTrue(store.verifyMemoryPin(userId, "1234"))
        assertFalse(store.verifyMemoryPin(userId, "0000"))

        // 新实例等价于进程重启后重新读取本地加密偏好。
        val reopened = SecureStore(ApplicationProvider.getApplicationContext<Context>())
        assertTrue(reopened.hasMemoryPin(userId))
        assertTrue(reopened.verifyMemoryPin(userId, "1234"))

        assertFalse(store.hasMemoryKeyVerified(userId))
        store.markMemoryKeyVerified(userId)
        assertTrue(store.hasMemoryKeyVerified(userId))
        assertFalse(store.wasMemoryPinPrompted(userId))
        store.markMemoryPinPrompted(userId)
        assertTrue(store.wasMemoryPinPrompted(userId))

        store.clearMemoryPin(userId)
        assertFalse(store.hasMemoryPin(userId))
    }

    @Test
    fun decodesBackendMemoryPayload() {
        // 与后端 tests/test_open_api_memory.py 的实际响应字段保持一致。
        val raw = """
            {
              "userId": "user-1",
              "basicInfo": [
                {"key": "name", "label": "姓名", "value": "张三"},
                {"key": "hobbies", "label": "爱好", "value": ["跑步", "阅读"]}
              ],
              "profileItems": [
                {
                  "id": "m1",
                  "content": "用英文",
                  "createdAt": "2026-12-01T00:00:00Z",
                  "updatedAt": "2026-12-01T00:00:00Z"
                }
              ],
              "profileText": "1. 用英文",
              "updatedAt": "2026-12-01T00:00:00Z"
            }
        """.trimIndent()
        val data = Json { ignoreUnknownKeys = true }
            .decodeFromString<UserMemoryDto>(raw)
        assertEquals("user-1", data.userId)
        assertEquals("姓名", data.basicInfo.first().label)
        assertEquals("跑步、阅读", data.basicInfo[1].value.asDisplayTextForTest())
        assertEquals("用英文", data.profileItems.first().content)
        assertEquals("1. 用英文", data.profileText)
        assertEquals("2026-12-01T00:00:00Z", data.updatedAt)
    }

    @Test
    fun keyPanel_showsMismatchError() {
        show(MemoryUi(stage = MemoryStage.KEY))
        compose.onNodeWithText("验证 API Key").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextInput("oh_wrong_key")
        compose.onNodeWithText("验证").performClick()
        compose.onNodeWithText("API Key 与当前账户不一致").assertIsDisplayed()
    }

    @Test
    fun pinPanel_wrongPinShowsError() {
        show(MemoryUi(stage = MemoryStage.PIN, pinSet = true, pinError = true))
        compose.onNodeWithText("输入密码").assertIsDisplayed()
        compose.onNodeWithText("密码错误").assertIsDisplayed()
    }

    @Test
    fun pinPanel_fourthDigitSubmitsImmediately() {
        var submitted: String? = null
        show(MemoryUi(stage = MemoryStage.PIN, pinSet = true), onUnlock = { submitted = it })
        enterPin("1234")
        assertEquals("1234", submitted)
    }

    @Test
    fun pinPanel_verifyingShowsProgress() {
        show(MemoryUi(stage = MemoryStage.PIN, pinSet = true, pinVerifying = true))
        compose.onNodeWithText("校验中…").assertIsDisplayed()
    }

    @Test
    fun content_loadingShowsProgress() {
        show(MemoryUi(stage = MemoryStage.CONTENT, loading = true))
        compose.onNodeWithText("正在加载…").assertIsDisplayed()
    }

    @Test
    fun content_showsBasicInfoAndProfile() {
        show(
            MemoryUi(
                stage = MemoryStage.CONTENT,
                data = UserMemoryDto(
                    basicInfo = listOf(
                        MemoryInfoItemDto(
                            key = "name",
                            label = "姓名",
                            value = JsonPrimitive("张三"),
                        )
                    ),
                    profileItems = listOf(
                        MemoryProfileItemDto(id = "m1", content = "喜欢清淡饮食")
                    ),
                ),
            )
        )
        compose.onNodeWithText("基础信息").assertIsDisplayed()
        compose.onNodeWithText("姓名").assertIsDisplayed()
        compose.onNodeWithText("张三").assertIsDisplayed()
        compose.onNodeWithText("用户画像").assertIsDisplayed()
        compose.onNodeWithText("喜欢清淡饮食").assertIsDisplayed()
        compose.onNodeWithText("设置密码").assertIsDisplayed()
    }

    @Test
    fun content_rendersListValue() {
        show(
            MemoryUi(
                stage = MemoryStage.CONTENT,
                data = UserMemoryDto(
                    basicInfo = listOf(
                        MemoryInfoItemDto(
                            key = "hobbies",
                            label = "爱好",
                            value = JsonArray(listOf(JsonPrimitive("跑步"), JsonPrimitive("阅读"))),
                        )
                    )
                ),
            )
        )
        compose.onNodeWithText("爱好").assertIsDisplayed()
        compose.onNodeWithText("跑步、阅读").assertIsDisplayed()
    }

    @Test
    fun content_fallsBackToProfileText() {
        show(
            MemoryUi(
                stage = MemoryStage.CONTENT,
                data = UserMemoryDto(profileText = "1. 喜欢咖啡\n2. 不喝酒"),
            )
        )
        compose.onNodeWithText("用户画像").assertIsDisplayed()
        compose.onNodeWithText("喜欢咖啡").assertIsDisplayed()
        compose.onNodeWithText("不喝酒").assertIsDisplayed()
    }

    @Test
    fun content_emptyShowsPlaceholder() {
        show(MemoryUi(stage = MemoryStage.CONTENT, data = UserMemoryDto()))
        compose.onNodeWithText("暂无记忆").assertIsDisplayed()
    }

    @Test
    fun content_errorShowsRetry() {
        show(MemoryUi(stage = MemoryStage.CONTENT, error = "当前 Key 未开通记忆权限，请联系管理员"))
        compose.onNodeWithText("当前 Key 未开通记忆权限，请联系管理员").assertIsDisplayed()
        compose.onNodeWithText("重试").assertIsDisplayed()
    }

    @Test
    fun askSetPin_skipInvokesCallback() {
        var skipped = false
        show(
            MemoryUi(
                stage = MemoryStage.CONTENT,
                data = UserMemoryDto(
                    basicInfo = listOf(
                        MemoryInfoItemDto(key = "city", label = "所在城市", value = JsonPrimitive("上海"))
                    )
                ),
                askSetPin = true,
            ),
            onSkipSetPin = { skipped = true },
        )
        compose.onNodeWithText("设置 4 位数字密码？").assertIsDisplayed()
        compose.onNodeWithText("仅保存在本机").assertIsDisplayed()
        compose.onNodeWithText("暂不设置").performClick()
        assertTrue(skipped)
    }

    @Test
    fun pinEditor_confirmMatchingPin() {
        var submitted: String? = null
        show(
            MemoryUi(
                stage = MemoryStage.CONTENT,
                pinEditor = MemoryPinEditor.SET,
            ),
            onSubmitPin = { pin ->
                submitted = pin
                true
            },
        )
        compose.onNodeWithText("设置密码").assertIsDisplayed()
        compose.onNodeWithText("输入 4 位数字密码").assertIsDisplayed()
        enterPin("1234")
        compose.onNodeWithText("再次输入密码").assertIsDisplayed()
        enterPin("1234")
        assertEquals("1234", submitted)
    }

    private fun enterPin(pin: String) {
        pin.forEach { digit ->
            compose.onNodeWithContentDescription(digit.toString()).performClick()
        }
    }

    private fun show(
        memory: MemoryUi,
        onVerifyKey: (String) -> Boolean = { false },
        onUnlock: (String) -> Unit = {},
        onSkipSetPin: () -> Unit = {},
        onSubmitPin: (String) -> Boolean = { true },
    ) {
        compose.setContent {
            OceanHarnessTheme {
                MemoryScreen(
                    state = ChatUiState(memory = memory),
                    onBack = {},
                    onVerifyKey = onVerifyKey,
                    onUnlock = onUnlock,
                    onForgotPin = {},
                    onSkipSetPin = onSkipSetPin,
                    onRequestSetPin = {},
                    onRequestRemovePin = {},
                    onRemovePin = {},
                    onSubmitPin = onSubmitPin,
                    onDismissPinEditor = {},
                    onRetry = {},
                )
            }
        }
    }
}

private fun JsonElement?.asDisplayTextForTest(): String = when (this) {
    null -> ""
    is JsonPrimitive -> content
    is JsonArray -> joinToString("、") { element -> element.asDisplayTextForTest() }
    else -> toString()
}