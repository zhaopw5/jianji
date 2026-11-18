package com.zpw.jianji

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.zpw.jianji.feature.editor.RecordState
import com.zpw.jianji.prototype.*
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf
import android.os.Looper
import kotlinx.coroutines.runBlocking

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w411dp-h891dp-xhdpi")
class EncryptionUiTest {
 val compose=createAndroidComposeRule<MainActivity>()
 @get:Rule val rules:RuleChain=RuleChain.outerRule(FreshRecordStorage(false)).around(compose)
 private fun awaitState(block:()->Boolean) { compose.waitUntil(60000){shadowOf(Looper.getMainLooper()).idle();block()} }
 @Test fun encryptUnlockEditAndBackgroundLockNeverShowPrivateTextInList() {
  val state=ViewModelProvider(compose.activity)[RecordState::class.java]
  awaitState { state.ready }
  val password="private-password-123"
  compose.runOnIdle { state.securityAction("setup",password.toCharArray(),password.toCharArray()) }
  awaitState { !state.securityBusy }; compose.runOnIdle { assertTrue(state.passwordConfigured); state.securityStatus=null }
  compose.onNodeWithContentDescription("新建随手记").performClick()
  compose.onNodeWithTag("editor-title").performTextInput("私密标题")
  compose.onNodeWithTag("editor-body").performTextInput("私密正文")
  awaitState { state.saveStatus=="已保存" }
  compose.onNodeWithContentDescription("返回").performClick();awaitState { state.page==Page.HOME }
  compose.onNodeWithText("私密标题").performClick()
  compose.runOnIdle { state.securityAction("encrypt",password.toCharArray()) };awaitState { !state.securityBusy }
  compose.runOnIdle { assertTrue(state.active!!.locked); state.securityStatus=null }
  compose.onNodeWithText("私密标题").assertDoesNotExist();compose.onNodeWithText("私密正文").assertDoesNotExist()
  compose.onNodeWithText("输入密码解锁").assertExists()
  compose.runOnIdle { state.securityAction("unlock",password.toCharArray()) };awaitState { !state.securityBusy }
  compose.runOnIdle { assertTrue(state.unlocked);state.securityStatus=null }
  compose.onNodeWithText("私密正文").assertExists();compose.onNodeWithText("编辑").performClick()
  compose.onNodeWithTag("editor-body").performTextReplacement("修改后的私密正文")
  awaitState { state.saveStatus=="已保存" }
  compose.runOnIdle { state.onBackground() }
  compose.onNodeWithText("修改后的私密正文").assertDoesNotExist()
  compose.runOnIdle { assertFalse(state.unlocked); assertTrue(state.unlockedImages.isEmpty());state.securityStatus=null;state.securityAction("unlock",password.toCharArray()) }
  awaitState { !state.securityBusy }
  compose.runOnIdle { state.securityStatus=null }
  compose.onNodeWithText("修改后的私密正文").assertExists()
  val id=state.active!!.id
  assertEquals("",runBlocking{state.repository.get(id)!!.body})
  compose.runOnIdle {
   state.edit(); state.draftBody="锁定前最后一笔"; state.onBackground()
   assertFalse(state.unlocked); assertTrue(state.securityBusy)
  }
  awaitState { !state.securityBusy }
  compose.runOnIdle { state.securityStatus=null; state.securityAction("unlock",password.toCharArray()) }
  awaitState { !state.securityBusy }
  compose.runOnIdle { state.securityStatus=null; assertEquals("锁定前最后一笔",state.active!!.body) }
 }
}
