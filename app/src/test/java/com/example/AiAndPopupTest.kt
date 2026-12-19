package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.AppCheckConfig
import com.example.data.AiAssistant
import com.example.data.AiReasoningLevel
import com.example.data.DualDexDirs
import com.example.data.RecycleItem
import com.example.data.SamsungCscHelper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class AiAndPopupTest {

    @Test
    fun parseActionBlocks_extractsStructuredActionsAndSkipsInvalidJson() {
        val raw = """
            I will update the config and check permissions.
            <<<DUALDEX_ACTION
            {"action":"edit_file","path":"/tmp/test.conf","description":"Enable debug","content":"debug=true\n"}
            >>>
            <<<DUALDEX_ACTION
            {not valid json}
            >>>
            <<<DUALDEX_ACTION
            {"action":"run_command","command":"ls -la /tmp","description":"List directory"}
            >>>
        """.trimIndent()

        val actions = AiAssistant.parseActionBlocks(raw)
        assertEquals(2, actions.size)

        assertEquals("edit_file", actions[0].actionType)
        assertEquals("/tmp/test.conf", actions[0].path)
        assertEquals("Enable debug", actions[0].description)
        assertEquals("debug=true\n", actions[0].content)
        assertFalse(actions[0].applied)

        assertEquals("run_command", actions[1].actionType)
        assertEquals("ls -la /tmp", actions[1].command)
        assertEquals("List directory", actions[1].description)
    }

    @Test
    fun stripActionBlocksForDisplay_removesJsonBlocksCleanly() {
        val raw = """
            Here is the proposed change:
            <<<DUALDEX_ACTION
            {"action":"create_folder","path":"/tmp/newdir","description":"Create folder"}
            >>>
            Tap Apply below when ready.
        """.trimIndent()

        val clean = AiAssistant.stripActionBlocksForDisplay(raw)
        assertTrue(clean.contains("Here is the proposed change:"))
        assertTrue(clean.contains("Tap Apply below when ready."))
        assertFalse(clean.contains("DUALDEX_ACTION"))
        assertFalse(clean.contains("create_folder"))
    }

    @Test
    fun appCheckConfig_tracksExplicitCustomTokenAndResetsCleanly() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        AppCheckConfig.clearDebugToken(ctx)
        assertFalse(AppCheckConfig.hasExplicitDebugToken(ctx))
        assertNull(AppCheckConfig.getCustomDebugToken(ctx))

        AppCheckConfig.saveCustomDebugToken(ctx, "  demo-token-123  ")
        assertTrue(AppCheckConfig.hasExplicitDebugToken(ctx))
        assertEquals("demo-token-123", AppCheckConfig.getCustomDebugToken(ctx))

        AppCheckConfig.clearDebugToken(ctx)
        assertFalse(AppCheckConfig.hasExplicitDebugToken(ctx))
        assertNull(AppCheckConfig.getCustomDebugToken(ctx))
    }

    @Test
    fun parseActionBlocks_parsesPatchApkSdkParameters() {
        val raw = """
            I will update targetSdkVersion to Android 13, strip signatures, and prepare signing.
            <<<DUALDEX_ACTION
            {"action":"patch_apk_sdk","path":"/storage/emulated/0/Download/old.apk","min_sdk":24,"target_sdk":33,"description":"Target Android 13"}
            >>>
        """.trimIndent()
        val parsed = AiAssistant.parseActionBlocks(raw)
        assertEquals(1, parsed.size)
        assertEquals("patch_apk_sdk", parsed[0].actionType)
        assertEquals("/storage/emulated/0/Download/old.apk", parsed[0].path)
        assertEquals(24, parsed[0].minSdk)
        assertEquals(33, parsed[0].targetSdk)
    }

    @Test
    fun recycleBin_autoPurgesItemsOlderThanSevenDaysAndKeepsRecentOnes() = runBlocking {
        val tempRecycle = kotlin.io.path.createTempDirectory("dualdex_recycle_test").toFile()
        try {
            val now = 1_700_000_000_000L
            val eightDaysAgo = now - (8 * DualDexDirs.DAY_MS)
            val twoDaysAgo = now - (2 * DualDexDirs.DAY_MS)

            val oldFile = File(tempRecycle, "${eightDaysAgo}_old.txt").apply {
                writeText("expired")
                setLastModified(eightDaysAgo)
            }
            val freshFile = File(tempRecycle, "${twoDaysAgo}_fresh.txt").apply {
                writeText("keep")
                setLastModified(twoDaysAgo)
            }

            val purged = DualDexDirs.purgeExpiredInDir(tempRecycle, nowMs = now, retentionDays = 7)
            assertEquals(1, purged)
            assertFalse(oldFile.exists())
            assertTrue(freshFile.exists())

            val item = RecycleItem(
                trashName = freshFile.name,
                trashPath = freshFile.absolutePath,
                originalPath = "/storage/emulated/0/fresh.txt",
                originalName = "fresh.txt",
                deletedAtMs = twoDaysAgo,
                isDirectory = false,
                sizeBytes = 4L
            )
            assertEquals(5, item.remainingDays(nowMs = now))
        } finally {
            tempRecycle.deleteRecursively()
        }
    }

    @Test
    fun parseToolCalls_extractsInspectionToolsAndStripsFromDisplay() {
        val raw = """
            Let me check that directory first.
            <<<DUALDEX_TOOL
            {"tool":"list_dir","path":"/storage/emulated/0/Download"}
            >>>
            <<<DUALDEX_TOOL
            {"tool":"read_file","path":"/storage/emulated/0/Download/test.smali","max_chars":8000}
            >>>
        """.trimIndent()
        val tools = AiAssistant.parseToolCalls(raw)
        assertEquals(2, tools.size)
        assertEquals("list_dir", tools[0].tool)
        assertEquals("/storage/emulated/0/Download", tools[0].path)
        assertEquals("read_file", tools[1].tool)
        assertEquals(8000, tools[1].maxChars)

        val display = AiAssistant.stripControlBlocksForDisplay(raw)
        assertTrue(display.contains("Let me check that directory first."))
        assertFalse(display.contains("DUALDEX_TOOL"))
        assertFalse(display.contains("list_dir"))
    }

    @Test
    fun aiDeviceContext_andReasoningLevels_areDynamicAndOrdered() {
        val ctxLine = AiAssistant.deviceContextLine()
        assertTrue(ctxLine.contains("Android"))
        assertTrue(ctxLine.contains("API"))
        assertEquals(AiReasoningLevel.SMART, AiReasoningLevel.fromName("unknown"))
        assertEquals(AiReasoningLevel.DEEP, AiReasoningLevel.fromName("DEEP"))
        assertEquals(AiReasoningLevel.FAST, AiReasoningLevel.fromName("fast"))
    }

    @Test
    fun aiCombinedOutput_separatesToolCallsActionsAndCleanText() {
        val raw = """
            Inspecting project first and preparing your Android 17 patch.
            <<<DUALDEX_TOOL
            {"tool":"inspect_apk","path":"/storage/emulated/0/Download/sample.apk"}
            >>>
            <<<DUALDEX_ACTION
            {"action":"patch_apk_sdk","path":"/storage/emulated/0/Download/sample.apk","target_sdk":37,"description":"Update targetSdk to API 37"}
            >>>
            <<<DUALDEX_ACTION
            {"action":"create_file","path":"/storage/emulated/0/DualDex/notes.txt","content":"hello","description":"Save notes"}
            >>>
        """.trimIndent()
        assertEquals(1, AiAssistant.parseToolCalls(raw).size)
        val actions = AiAssistant.parseActionBlocks(raw)
        assertEquals(2, actions.size)
        assertEquals(37, actions[0].targetSdk)
        assertEquals("create_file", actions[1].actionType)
        val clean = AiAssistant.stripControlBlocksForDisplay(raw)
        assertTrue(clean.contains("Android 17"))
        assertFalse(clean.contains("DUALDEX_TOOL"))
        assertFalse(clean.contains("DUALDEX_ACTION"))
    }

    @Test
    fun samsungCscHelper_buildsValidAtAndWirelessAdbCommands() {
        val at = SamsungCscHelper.buildAtCommands("xsg")
        assertTrue(at.any { it.second == "AT+PRECONFG=1,0" })
        assertTrue(at.any { it.second == "AT+PRECONFG=2,XSG" })
        val adb = SamsungCscHelper.buildWirelessAdbCommands()
        assertTrue(adb.any { it.second.contains("adb pair") })
        assertTrue(adb.any { it.second.contains("getenforce") })
    }
}
