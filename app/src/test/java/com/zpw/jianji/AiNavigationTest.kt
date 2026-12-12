package com.zpw.jianji

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.rules.RuleChain
import org.junit.Before
import com.zpw.jianji.feature.editor.RecordState
import androidx.lifecycle.ViewModelProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class AiNavigationTest {
    val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(FreshRecordStorage()).around(compose)
    @Before fun awaitRecords() { compose.awaitRecordCondition { ViewModelProvider(compose.activity)[RecordState::class.java].ready } }
    @Test fun visibleNavigationAndRelayPresetHaveNoDebugMenu() {
        compose.onNodeWithText("AI 助手").performClick()
        compose.onNodeWithText("查看加载状态").assertDoesNotExist()
        compose.onNodeWithText("查看错误状态").assertDoesNotExist()
        compose.onNodeWithContentDescription("对话菜单").assertDoesNotExist()
        compose.onNodeWithText("历史对话").performClick()
        compose.onNodeWithText("还没有对话").assertExists()
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithText("想聊些什么").performTextInput("尚未发送的问题")
        compose.onNodeWithContentDescription("＋ 新建对话").performClick()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithText("尚未发送的问题").assertExists()
        compose.onNodeWithText("AI 配置").performClick()
        compose.onNodeWithText("导出日志").assertIsDisplayed()
        compose.onNodeWithText("sub2API / 自定义中转").performClick()
        compose.onNodeWithText("Responses（OpenAI / sub2API）").assertExists()
        compose.onNodeWithText("服务地址").performScrollTo().performTextInput("https://relay.example/v1")
        compose.onNodeWithText("模型 ID").performScrollTo().performTextInput("allowed-model")
        compose.onNodeWithText("请求地址：https://relay.example/v1/responses", substring = true).performScrollTo().assertExists()
        compose.onNodeWithText("保存连接").performScrollTo().performClick()
        compose.onNodeWithText("请检查 HTTPS 地址、模型、密钥，并确认数据传输说明。").performScrollTo().assertExists()
    }
}
