package com.zpw.jianji

import android.net.Uri
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.zpw.jianji.feature.ai.AiViewModel
import com.zpw.jianji.core.ai.DiagnosticStore
import org.junit.rules.RuleChain
import org.junit.Before
import com.zpw.jianji.feature.editor.RecordState
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DiagnosticsExportTest {
    val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(FreshRecordStorage()).around(compose)
    @Before fun awaitRecords() { compose.awaitRecordCondition { ViewModelProvider(compose.activity)[RecordState::class.java].ready } }
    @Test fun exportWritesSelectedDocumentAndCancelDoesNotWrite() {
        val vm = ViewModelProvider(compose.activity)[AiViewModel::class.java]
        val logs = DiagnosticStore(compose.activity)
        logs.clear(); logs.append("test-request", 20, "failure", "reason=sse_missing_completion")
        val bytes = ByteArrayOutputStream()
        val uri = Uri.parse("content://test/diagnostics.txt")
        shadowOf(compose.activity.contentResolver).registerOutputStream(uri, bytes)
        compose.runOnIdle { vm.exportLogs(null) }
        assertEquals(0, bytes.size())
        compose.runOnIdle { assertEquals("已取消导出", vm.logStatus); vm.exportLogs(uri) }
        compose.waitUntil(10000) { shadowOf(android.os.Looper.getMainLooper()).idle(); !vm.logBusy }
        assertTrue(bytes.toString("UTF-8").contains("sse_missing_completion"))
        compose.runOnIdle { assertTrue(vm.logStatus!!.contains("已导出")) }
        val badUri = Uri.parse("content://test/unwritable.txt")
        shadowOf(compose.activity.contentResolver).registerOutputStream(badUri, object : OutputStream() {
            override fun write(b: Int) { throw IOException("test secret path") }
        })
        compose.runOnIdle { vm.exportLogs(badUri) }
        compose.waitUntil(10000) { shadowOf(android.os.Looper.getMainLooper()).idle(); !vm.logBusy }
        compose.runOnIdle { assertTrue(vm.logStatus!!.startsWith("导出失败")); assertFalse(vm.logStatus!!.contains("secret")) }
        logs.clear()
    }
}
