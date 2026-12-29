package com.oceanharness.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.oceanharness.app.data.Credentials
import com.oceanharness.app.data.OceanRepository
import com.oceanharness.app.data.SecureStore
import com.oceanharness.app.ui.AppScreen
import com.oceanharness.app.ui.ChatUiState
import com.oceanharness.app.ui.MemoryKeyPurpose
import com.oceanharness.app.ui.MemoryPinEditor
import com.oceanharness.app.ui.MemoryStage
import com.oceanharness.app.ui.MemoryUi
import java.net.ServerSocket
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 忘记密码闭环回归：账号模式重验邮箱后必须直接进入设置新密码，
 * 不能停在解锁页（PIN 已清空，任何输入都报密码错误的死循环）。
 */
@RunWith(AndroidJUnit4::class)
class MemoryResetFlowTest {

    private lateinit var store: SecureStore
    private lateinit var vm: OceanViewModel
    private lateinit var repo: OceanRepository
    private val userId = "ohapp_reset_flow_${System.nanoTime()}"
    private val email = "reset-flow@example.com"
    // 本机拒绝连接的端口：restoreSession 立即失败，不触网。
    private val deadPort = ServerSocket(0).use { it.localPort }

    @Before
    fun setUp() {
        store = SecureStore(ApplicationProvider.getApplicationContext())
        store.saveAccount(
            token = "test-token",
            expiresAt = System.currentTimeMillis() + 30L * 24 * 60 * 60 * 1000,
            userId = userId,
            nickname = "测试",
            email = email,
            phone = "",
        )
        store.baseUrl = "http://127.0.0.1:$deadPort"
        store.setMemoryPin(userId, "1234")
        store.markMemoryKeyVerified(userId)
        vm = OceanViewModel(ApplicationProvider.getApplicationContext<Application>())
        repo = repoOf(vm)
        // 等 restoreSession 失败落定（SETUP），避免它稍后覆盖记忆页状态。
        awaitState("restoreSession 落定") { !vm.state.value.booting }
        // 模拟账号登录完成后的现场（正常由 applyCatalog + repo.adopt 写入）。
        // restoreSession 失败可能已 logout 清掉存储，这里重新落盘。
        store.saveAccount(
            token = "test-token",
            expiresAt = System.currentTimeMillis() + 30L * 24 * 60 * 60 * 1000,
            userId = userId,
            nickname = "测试",
            email = email,
            phone = "",
        )
        repo.adopt(
            Credentials(
                baseUrl = "http://127.0.0.1:$deadPort",
                accessToken = "test-token",
                userId = userId,
                tokenExpiresAt = System.currentTimeMillis() + 30L * 24 * 60 * 60 * 1000,
            )
        )
        updateState {
            it.copy(
                screen = AppScreen.PROFILE,
                userId = userId,
                isAccount = true,
                userEmail = email,
            )
        }
    }

    private fun repoOf(vm: OceanViewModel): OceanRepository {
        val field = OceanViewModel::class.java.getDeclaredField("repo")
        field.isAccessible = true
        return field.get(vm) as OceanRepository
    }

    @After
    fun tearDown() {
        store.clearMemoryPin(userId)
        store.clearKey()
    }

    @Test
    fun forgotPin_emailVerify_opensSetPinDirectly() {
        vm.openMemory()
        assertEquals(MemoryStage.PIN, vm.state.value.memory.stage)

        vm.forgotMemoryPin()
        assertEquals(MemoryStage.KEY, vm.state.value.memory.stage)
        assertEquals(MemoryKeyPurpose.RESET, vm.state.value.memory.keyPurpose)

        assertTrue(
            "isAccount=${repo.isAccount} storeEmail='${store.userEmail}' stateEmail='${vm.state.value.userEmail}'",
            vm.verifyMemoryKey(email),
        )
        val memory = vm.state.value.memory
        assertEquals(MemoryStage.CONTENT, memory.stage)
        assertEquals(MemoryPinEditor.SET, memory.pinEditor)
        assertFalse(memory.pinSet)
        assertFalse(store.hasMemoryPin(userId))
    }

    @Test
    fun unlock_withoutStoredPin_opensSetPinInsteadOfError() {
        // 复现旧 bug 现场：停留在解锁页但 PIN 记录已被清除。
        store.clearMemoryPin(userId)
        updateState {
            it.copy(
                screen = AppScreen.MEMORY,
                memory = MemoryUi(stage = MemoryStage.PIN, pinSet = true),
            )
        }

        vm.unlockMemory("0000")
        val memory = vm.state.value.memory
        assertEquals(MemoryStage.CONTENT, memory.stage)
        assertEquals(MemoryPinEditor.SET, memory.pinEditor)
        assertFalse(memory.pinError)
    }

    @Test
    fun firstVerify_withoutPin_goesToContent() {
        store.clearMemoryPin(userId)
        vm.openMemory()
        assertEquals(MemoryStage.CONTENT, vm.state.value.memory.stage)

        // 已验证过再走一次 KEY 面板（FIRST 用途），无 PIN 也应进内容页而不是解锁页。
        updateState { it.copy(memory = MemoryUi(stage = MemoryStage.KEY)) }
        assertTrue(vm.verifyMemoryKey(email))
        assertEquals(MemoryStage.CONTENT, vm.state.value.memory.stage)
        assertFalse(vm.state.value.memory.pinSet)
    }

    private fun awaitState(message: String, timeoutMs: Long = 10_000, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate()) {
            if (System.currentTimeMillis() > deadline) error("等待超时：$message")
            Thread.sleep(50)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun updateState(transform: (ChatUiState) -> ChatUiState) {
        val field = OceanViewModel::class.java.getDeclaredField("_state")
        field.isAccessible = true
        val flow = field.get(vm) as MutableStateFlow<ChatUiState>
        flow.value = transform(flow.value)
    }
}
