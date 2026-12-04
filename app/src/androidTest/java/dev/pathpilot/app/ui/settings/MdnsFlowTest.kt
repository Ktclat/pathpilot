package dev.pathpilot.app.ui.settings

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.pathpilot.app.MainActivity
import dev.pathpilot.app.runtime.LocalAddressKind
import dev.pathpilot.app.runtime.LocalMdnsManager
import dev.pathpilot.app.runtime.McpRuntime
import dev.pathpilot.app.runtime.McpService
import dev.pathpilot.app.runtime.MdnsEndpoint
import dev.pathpilot.app.runtime.RouterRuntime
import dev.pathpilot.app.runtime.RouterService
import dev.pathpilot.app.settings.MdnsSettings
import dev.pathpilot.core.mcp.McpClient
import dev.pathpilot.core.mcp.McpConnection
import java.net.Proxy
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MdnsFlowTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun sharingViaDirectAddressesAndSystemMdnsResolution() = OfflineMcpFixture().use { upstream ->
        val store = captureStore()
        val original = store.backupSnapshot(includeCodexSessions = true)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val mdns = LocalMdnsManager.get(context)
        val connection = McpConnection(id = "mdns-fixture", name = "mDNS 测试连接",
            url = upstream.url, bearerToken = upstream.token)
        try {
            prepareChineseCapture(store)
            store.updateConfig { it.copy(port = 8317) }
            store.updateMcpSettings { it.copy(port = 8318, connections = listOf(connection)) }
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                val defaultUrl = "http://pathpilot.local:8317/v1"
                val loopbackUrl = "http://127.0.0.1:8317/v1"
                compose.waitUntil(45_000) { urlIsPresent(loopbackUrl) }
                compose.onNodeWithText(loopbackUrl).assertIsDisplayed()
                compose.onNode(hasText("局域网") and hasClickAction()).performClick()
                compose.onNodeWithText(defaultUrl).assertDoesNotExist()
                compose.onNode(hasText("本机") and hasClickAction()).performClick()
                compose.onNodeWithContentDescription("模型共享总开关").performClick()
                compose.waitUntil(30_000) {
                    RouterRuntime.state.value.running && MdnsEndpoint.MODELS in mdns.state.value.endpoints
                }
                compose.onNodeWithText(loopbackUrl).assertIsDisplayed()
                compose.captureSettingsScreenshot("51-model-loopback", internalStorage = true)

                val addresses = RouterRuntime.state.value.addresses.filter {
                    it.kind != LocalAddressKind.CELLULAR && it.kind != LocalAddressKind.VPN
                }
                val lanUrl = "http://${addresses.first().ip}:8317/v1"
                compose.onNode(hasText("局域网") and hasClickAction()).performClick()
                compose.onNodeWithText(lanUrl).assertIsDisplayed()
                compose.captureSettingsScreenshot("52-model-lan-ip", internalStorage = true)
                val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).build()
                for (url in listOf(loopbackUrl, lanUrl, defaultUrl)) {
                    val request = Request.Builder().url("$url/models")
                        .header("Authorization", "Bearer ${store.config.value.accessKey}").build()
                    client.newCall(request).execute().use { assertEquals(url, 200, it.code) }
                }
                compose.onNodeWithText("${addresses.size + 1} 个地址").performClick()
                compose.onNodeWithText("pathpilot.local").performClick()
                compose.onNodeWithText(defaultUrl).assertIsDisplayed()
                compose.onNodeWithText("客户端无法解析时，改用 IP 地址。").assertIsDisplayed()
                compose.captureSettingsScreenshot("53-model-mdns", internalStorage = true)

                navigation("MCP").performClick()
                compose.onNodeWithText(connection.name).performClick()
                compose.onNodeWithText("http://127.0.0.1:8318/mcp/${connection.id}").assertIsDisplayed()
                compose.onNodeWithContentDescription("MCP 共享").performClick()
                compose.waitUntil(30_000) {
                    McpRuntime.state.value.running && mdns.state.value.endpoints == setOf(MdnsEndpoint.MODELS, MdnsEndpoint.MCP)
                }
                val mcpOrigin = "http://pathpilot.local:8318"
                val downstream = McpConnection(name = "mDNS client", url = "$mcpOrigin/mcp/${connection.id}",
                    bearerToken = store.mcp.value.accessKey)
                val mcpClient = client.newBuilder().addInterceptor { chain ->
                    chain.proceed(chain.request().newBuilder().header("Origin", mcpOrigin).build())
                }.build()
                McpClient(downstream, httpClient = mcpClient).use {
                    assertEquals("2025-11-25", it.connect().protocolVersion)
                }
                compose.captureSettingsScreenshot("54-mcp-loopback", internalStorage = true)
                compose.onNodeWithContentDescription("返回").performClick()

                navigation("设置").performClick()
                openMdns()
                compose.onNodeWithText("启用局域网域名").assertIsOn()
                compose.captureSettingsScreenshot("55-mdns-settings", internalStorage = true)
                compose.onNodeWithText("主机名").performTextReplacement("Studio-Pilot.local")
                hideCaptureKeyboard()
                compose.onNodeWithText("保存").performClick()
                compose.waitUntil(30_000) { mdns.state.value.domain == "studio-pilot.local" }
                navigation("共享").performClick()
                compose.onNodeWithText("http://studio-pilot.local:8317/v1").assertIsDisplayed()

                activity.recreate()
                compose.waitUntil(45_000) {
                    urlIsPresent("http://studio-pilot.local:8317/v1")
                }
                navigation("设置").performClick()
                openMdns()
                compose.onNodeWithText("启用局域网域名").performClick().assertIsOff()
                compose.onNodeWithText("保存").performClick()
                compose.waitUntil(30_000) { !store.preferences.value.mdns.enabled && mdns.state.value.domain == null }
                assertEquals(MdnsSettings(false, "studio-pilot"), store.preferences.value.mdns)
                assertEquals(true, RouterRuntime.state.value.running && McpRuntime.state.value.running)
                navigation("共享").performClick()
                compose.onNodeWithText(lanUrl).assertIsDisplayed()
                compose.onNodeWithText("http://studio-pilot.local:8317/v1").assertDoesNotExist()
            }
        } finally {
            RouterService.stop(context)
            McpService.stop(context)
            store.restoreBackup(original, restoreConnectionSettings = true)
        }
    }

    private fun navigation(title: String) = compose.onNode(hasText(title) and hasClickAction())

    private fun urlIsPresent(url: String) = compose.onAllNodesWithText(url)
        .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()

    private fun openMdns() {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("局域网域名（mDNS）"))
        compose.onNodeWithText("局域网域名（mDNS）").performClick()
    }
}
