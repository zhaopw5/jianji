package com.zpw.jianji

import com.zpw.jianji.core.ai.AiConnection
import com.zpw.jianji.core.ai.AiOrganizeConsent
import com.zpw.jianji.core.ai.AiProtocol
import com.zpw.jianji.core.ai.OrganizedChecklist
import com.zpw.jianji.core.ai.SavedConnection
import com.zpw.jianji.feature.ai.OrganizeRequestState
import com.zpw.jianji.feature.ai.organizeConfigChanged
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AiOrganizeConsentTest {
    private val connection = AiConnection("https://example.com/v1", "organize-model", AiProtocol.CHAT_COMPLETIONS)

    @Test fun configChangeAfterConsentIsDetectedIncludingApiKey() {
        val pending = SavedConnection(connection, "test-secret-old")
        assertFalse(organizeConfigChanged(pending, pending))
        assertTrue(organizeConfigChanged(SavedConnection(connection.copy(model = "other"), "test-secret-old"), pending))
        assertTrue(organizeConfigChanged(SavedConnection(connection, "test-secret-new"), pending))
        assertTrue(organizeConfigChanged(null, pending))
    }

    @Test fun consentSnapshotCarriesNoApiKeyType() {
        val fields = AiOrganizeConsent::class.java.declaredFields.map { it.name }
        assertFalse(fields.any { it.contains("key", ignoreCase = true) })
        val consent = AiOrganizeConsent("entry", 3, 7, "标题", "正文", connection)
        assertFalse(consent.toString().contains("test-secret"))
    }

    @Test fun staleGenerationCannotOverwriteNewRequestState() {
        val state = OrganizeRequestState()
        val requestA = state.begin()
        state.cancel()
        val requestB = state.begin()
        val previewA = OrganizedChecklist("A", emptyList(), emptyList(), emptyList())
        val previewB = OrganizedChecklist("B", emptyList(), emptyList(), emptyList())

        state.complete(requestA, previewA)
        state.fail(requestA, "旧请求失败")
        state.finish(requestA)

        assertTrue("B 仍在进行中", state.busy)
        assertNull("A 不能写入 B 的错误", state.error)
        assertNull("A 不能写入 B 的预览", state.preview)
        state.complete(requestB, previewB)
        assertFalse(state.busy)
        assertEquals("B", state.preview?.title)
    }
}
