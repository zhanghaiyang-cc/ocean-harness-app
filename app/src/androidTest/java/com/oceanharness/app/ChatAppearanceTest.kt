package com.oceanharness.app

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.oceanharness.app.data.AgentDto
import com.oceanharness.app.data.RoleDto
import com.oceanharness.app.ui.ChatMessageUi
import com.oceanharness.app.ui.ChatRole
import com.oceanharness.app.ui.ChatScreen
import com.oceanharness.app.ui.ChatUiState
import com.oceanharness.app.ui.theme.AppStyle
import com.oceanharness.app.ui.theme.OceanHarnessTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ChatAppearanceTest {
    @get:Rule val compose = createComposeRule()
    private val agent = AgentDto(agentId = "travel", name = "出行助手")
    private val role = RoleDto(roleId = "trip", agentId = agent.agentId, name = "旅行规划")
    private val other = role.copy(roleId = "hotel", name = "住宿建议")
    private var selected: RoleDto? = null

    private val appearance = mutableStateOf(AppStyle.DEFAULT)
    private val dark = mutableStateOf(false)

    private fun show(state: ChatUiState, style: AppStyle = AppStyle.DEFAULT) {
        appearance.value = style
        compose.setContent {
            OceanHarnessTheme(appearance.value, dark.value) {
                ChatScreen(
                    state = state, onSend = {}, onStop = {}, onDraftChange = {}, onNewChat = {},
                    onOpenSession = {}, onDeleteSession = {}, onRenameSession = { _, _ -> },
                    onSelectScenario = { _, choice -> selected = choice }, onDismissScenarioSwitch = {},
                    onAddAttachments = { _, _ -> }, onRemoveAttachment = {}, onRefreshSessions = {},
                    onRefreshMessages = {}, onSetMessageExpanded = { _, _ -> }, onOpenSettings = {},
                    onOpenProfile = {}, onConsumeOpenHistoryDrawer = {}, onClearNotice = {},
                    onOpenTasks = {}, onTicketStart = {}, onTicketDetail = {}, onBatchDeleteSessions = {},
                    onInterjectQueued = {}, onEditQueued = {}, onDeleteQueued = {}, onMoveQueued = { _, _ -> },
                )
            }
        }
    }

    @Test fun selectScenarioFromToolbar() {
        show(ChatUiState(
            agent = agent, role = role, agents = listOf(agent),
            rolesByAgent = mapOf(agent.agentId to listOf(role, other)),
            messages = listOf(
                ChatMessageUi("1", ChatRole.USER, "周六从上海去杭州，上午九点前到。"),
                ChatMessageUi("2", ChatRole.ASSISTANT, "推荐 **G7503**，08:00 出发，08:52 抵达杭州东。"),
            ),
        ))
        compose.onNodeWithContentDescription("新会话").assertIsDisplayed()
        compose.onNodeWithText(agent.name).assertIsDisplayed().performClick()
        compose.onNodeWithText(other.name).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(other, selected) }
        compose.onNodeWithText(other.name).assertDoesNotExist()
        compose.onNodeWithContentDescription("历史会话").performClick()
        compose.onNodeWithText("我的").assertIsDisplayed()
    }

    @Test fun themesKeepChatAndActionsVisible() {
        show(ChatUiState(
            agent = agent, role = role,
            messages = listOf(
                ChatMessageUi("1", ChatRole.USER, "上海到杭州"),
                ChatMessageUi("2", ChatRole.ASSISTANT, "推荐 G7503，上午八点出发。"),
            ),
        ))
        for (style in AppStyle.entries) {
            for (night in listOf(false, true)) {
                compose.runOnIdle {
                    appearance.value = style
                    dark.value = night
                }
                compose.onNodeWithText(agent.name).assertIsDisplayed()
                compose.onNodeWithText("上海到杭州").assertIsDisplayed()
                compose.onNodeWithContentDescription("添加图片或文件").assertIsDisplayed()
            }
        }
    }

    @Test fun longAgentNameKeepsNewChatAccessible() {
        val longAgent = agent.copy(name = "旅行日程规划和酒店预订服务助手（国内长途出行）")
        show(ChatUiState(
            agent = longAgent, role = role, agents = listOf(longAgent),
            rolesByAgent = mapOf(agent.agentId to listOf(role, other)),
            messages = listOf(ChatMessageUi("1", ChatRole.USER, "上海到杭州")),
        ), AppStyle.PAPER)
        compose.onNodeWithContentDescription("新会话").assertIsDisplayed()
        compose.onNodeWithText(longAgent.name).performClick()
        compose.onNodeWithText(other.name).assertIsDisplayed()
    }

    @Test fun emptyAccountShowsDisabledMenu() {
        show(ChatUiState(), AppStyle.NOVA)
        compose.onNodeWithContentDescription("新会话").assertDoesNotExist()
        compose.onNodeWithText("选择 Agent").performClick()
        compose.onNodeWithText("该 Key 没有可用 Agent").assertIsNotEnabled()
    }
}
