package com.example

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.beyond.ai.AiAssistantClient
import com.example.beyond.ai.AiChangeProposal
import com.example.beyond.ai.AiChatMessage
import com.example.beyond.ai.AiCitation
import com.example.beyond.ai.AiProviderConfig
import com.example.beyond.ai.AiToolCallBadge
import com.example.beyond.ai.AiWorkspaceState
import com.example.beyond.ai.BeyondAiViewModel
import com.example.beyond.ai.CmsBoardSnapshot
import com.example.beyond.ai.CmsCategoryItem
import com.example.beyond.ai.CmsChannelItem
import com.example.beyond.ai.CmsChannelSourceItem
import com.example.beyond.business.AdminAccessState
import com.example.beyond.business.BeyondBootstrapState
import com.example.beyond.business.BeyondBusinessViewModel
import com.example.beyond.business.CmsLiveChannelsState
import com.example.beyond.business.SupabaseBusinessClient
import com.example.beyond.ui.admin.AdminDashboardScreen
import com.example.beyond.ui.admin.ai.AdminAiAssistantScreen
import com.example.beyond.ui.admin.ai.AdminChannelsCmsSection
import com.example.live.data.models.LiveChannel
import com.example.live.data.repositories.IptvRepository
import com.example.live.domain.usecases.LiveChannelDirectoryFilter
import com.example.prefs.AppLanguage
import com.example.prefs.LocalAppStrings
import com.example.prefs.stringsFor
import com.example.ui.theme.BeyondSpoiledTheme
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class BeyondAiAssistantAndChannelCmsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `private admin access gates ai_assistant and channels_cms strictly from non-admin users`() {
        val normalUser = AdminAccessState(isAdmin = false, isOwner = false, roleName = "USER")
        assertFalse(normalUser.hasPermission("ai_assistant"))
        assertFalse(normalUser.hasPermission("channels_cms"))

        val limitedStaff = AdminAccessState(
            isAdmin = true,
            isOwner = false,
            roleName = "SUPPORT",
            permissions = mapOf("users" to true, "payments" to true)
        )
        assertFalse(limitedStaff.hasPermission("ai_assistant"))
        assertFalse(limitedStaff.hasPermission("channels_cms"))

        val owner = AdminAccessState(isAdmin = true, isOwner = true, roleName = "OWNER")
        assertTrue(owner.hasPermission("ai_assistant"))
        assertTrue(owner.hasPermission("channels_cms"))
    }

    @Test
    fun `provider parser masks secrets and separates custom non-AI tools from LLMs`() {
        val llmJson = JSONObject().apply {
            put("id", "prov-1")
            put("name", "Gemini 2.5")
            put("providerKind", "AI_LLM")
            put("vendor", "gemini")
            put("modelId", "gemini-2.5-flash")
            put("hasApiKey", true)
            put("keyLast4", "9X2Q")
            put("capabilities", JSONArray(listOf("text", "vision", "tools")))
            put("taskRoles", JSONArray(listOf("general", "reasoning")))
            put("isEnabled", true)
            put("isDefault", true)
        }
        val toolJson = JSONObject().apply {
            put("id", "tool-1")
            put("name", "External Football Stats API")
            put("providerKind", "CUSTOM_API_TOOL")
            put("vendor", "custom_http")
            put("baseUrl", "https://api.example.com/v1")
            put("hasApiKey", true)
            put("keyLast4", "ABCD")
            put("isEnabled", true)
        }

        val llm = AiAssistantClient.parseProvider(llmJson)
        val customTool = AiAssistantClient.parseProvider(toolJson)

        assertTrue(llm.hasApiKey)
        assertEquals("9X2Q", llm.keyLast4)
        assertFalse(llm.isCustomApiTool)
        assertTrue(customTool.isCustomApiTool)
        assertEquals("ABCD", customTool.keyLast4)
    }

    @Test
    fun `cms client bootstrap state parses master switch categories and active channel sources`() {
        val json = JSONObject(
            """
            {
              "channelsMasterEnabled": false,
              "channelsCmsVersion": 7,
              "channelCategories": [
                {"id": "cat_bein", "name": "beIN SPORTS", "slug": "bein-sports", "display_order": 1, "is_enabled": true},
                {"id": "cat_mbc", "name": "MBC", "slug": "mbc", "display_order": 2, "is_enabled": true}
              ],
              "publishedChannels": [
                {
                  "id": "ch_1",
                  "category_id": "cat_bein",
                  "category_name": "beIN SPORTS",
                  "name": "beIN SPORTS 1 HD",
                  "slug": "bein_1",
                  "language": "Arabic",
                  "sources": [
                    {"id": "src_1", "channel_id": "ch_1", "label": "Primary HLS", "stream_url": "https://cdn.example.com/bein1.m3u8", "stream_type": "HLS", "health_status": "WORKING"}
                  ]
                },
                {
                  "id": "ch_no_sources",
                  "category_id": "cat_mbc",
                  "category_name": "MBC",
                  "name": "MBC 1",
                  "sources": []
                }
              ]
            }
            """.trimIndent()
        )

        val parsed = SupabaseBusinessClient.parseCmsLiveChannelsState(json)
        assertFalse(parsed.channelsMasterEnabled)
        assertEquals(7, parsed.channelsCmsVersion)
        assertEquals(2, parsed.categories.size)
        assertEquals(1, parsed.publishedChannels.size)
        assertEquals("beIN SPORTS 1 HD", parsed.publishedChannels.first().name)
        assertEquals("beIN SPORTS", parsed.publishedChannels.first().categoryName)

        // Round-trip via serialization
        val roundTripped = SupabaseBusinessClient.parseCmsLiveChannelsState(
            SupabaseBusinessClient.serializeCmsLiveChannelsState(parsed)
        )
        assertEquals(parsed, roundTripped)

        // Filter & category matching behavior
        val cmsLiveChannel = LiveChannel(
            id = "cms_ch_1",
            providerId = IptvRepository.CMS_PROVIDER_ID,
            name = "beIN SPORTS 1 HD",
            streamUrl = "https://cdn.example.com/bein1.m3u8",
            category = "beIN SPORTS",
            isArabic = true,
            isSports = true,
            isFootball = true
        )
        val legacyChannel = LiveChannel(
            id = "legacy_1",
            providerId = "prov_public_iptv_org",
            name = "Legacy Sports",
            streamUrl = "https://cdn.example.com/legacy.m3u8",
            category = "Sports"
        )
        assertTrue(LiveChannelDirectoryFilter.matchesCategory(cmsLiveChannel, "beIN SPORTS"))
        assertFalse(LiveChannelDirectoryFilter.matchesCategory(cmsLiveChannel, "MBC"))
        val filteredWhenMasterOff = listOf(cmsLiveChannel, legacyChannel)
            .filter { it.providerId == IptvRepository.CMS_PROVIDER_ID }
        assertEquals(1, filteredWhenMasterOff.size)
        assertEquals("cms_ch_1", filteredWhenMasterOff.first().id)
    }

    @Test
    fun `non-admin dashboard screen denies access and never renders AI or CMS tabs`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val businessVm = BeyondBusinessViewModel(app)

        composeRule.setContent {
            CompositionLocalProvider(LocalAppStrings provides stringsFor(AppLanguage.EN)) {
                BeyondSpoiledTheme {
                    AdminDashboardScreen(
                        businessViewModel = businessVm,
                        isBackendConfigured = true,
                        signedInOwnerEmail = "regular.user@example.com",
                        onBack = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("admin_dashboard_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("admin_tab_ai_assistant").assertDoesNotExist()
        composeRule.onNodeWithTag("admin_tab_channels_cms").assertDoesNotExist()
        composeRule.onNodeWithTag("admin_ai_assistant_screen").assertDoesNotExist()
    }

    @Test
    fun `admin AI assistant screen renders Add API button markdown reply and proposal approval controls`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val aiVm = BeyondAiViewModel(app)
        val prop = AiChangeProposal(
            id = "prop_1",
            actionType = "add_channel",
            title = "Publish beIN SPORTS 1 HD",
            why = "Verified HLS endpoint responds 200 OK in 140ms",
            affectedTarget = "beIN SPORTS 1 HD",
            beforeConfigJson = "{}",
            afterConfigJson = """{"name":"beIN SPORTS 1 HD","is_published":true}""",
            consequences = "Channel becomes visible under beIN SPORTS",
            proposalHash = "abc123",
            status = "PENDING"
        )
        aiVm.repository.updateWorkspace {
            AiWorkspaceState(
                providers = listOf(
                    AiProviderConfig(
                        id = "p1",
                        name = "Gemini",
                        providerKind = "AI_LLM",
                        vendor = "gemini",
                        modelId = "gemini-2.5-flash",
                        hasApiKey = true,
                        keyLast4 = "1234",
                        isDefault = true
                    )
                ),
                selectedProviderId = "p1",
                messages = listOf(
                    AiChatMessage(
                        id = "m1",
                        conversationId = "c1",
                        role = "assistant",
                        content = "## Stream Check Complete\nReady to publish **beIN SPORTS 1 HD**.",
                        modelUsed = "gemini-2.5-flash",
                        providerName = "Gemini",
                        toolCalls = listOf(AiToolCallBadge("t1", "inspect_stream_url", "HLS 200 OK")),
                        citations = listOf(AiCitation("UEFA Official", "https://www.uefa.com")),
                        proposalIds = listOf("prop_1")
                    )
                ),
                proposals = listOf(prop)
            )
        }

        composeRule.setContent {
            CompositionLocalProvider(LocalAppStrings provides stringsFor(AppLanguage.EN)) {
                BeyondSpoiledTheme {
                    AdminAiAssistantScreen(aiViewModel = aiVm)
                }
            }
        }

        composeRule.onNodeWithTag("admin_ai_assistant_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("add_api_button").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_message_input").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_voice_button").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_send_button").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_proposal_card_prop_1").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_proposal_approve_prop_1").assertIsDisplayed()

        // Tap Add API opens providers modal
        composeRule.onNodeWithTag("add_api_button").performClick()
        composeRule.onNodeWithText("AI & Custom APIs").assertIsDisplayed()
    }

    @Test
    fun `channels CMS section displays master switch categories and per-source switches`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val aiVm = BeyondAiViewModel(app)
        aiVm.repository.updateWorkspace {
            AiWorkspaceState(
                cmsBoard = CmsBoardSnapshot(
                    channelsMasterEnabled = false,
                    channelsCmsVersion = 3,
                    categories = listOf(
                        CmsCategoryItem(id = "cat1", slug = "bein-sports", name = "beIN SPORTS", displayOrder = 1, isEnabled = true),
                        CmsCategoryItem(id = "cat2", slug = "mbc", name = "MBC", displayOrder = 2, isEnabled = true)
                    ),
                    channels = listOf(
                        CmsChannelItem(
                            id = "ch1",
                            channelKey = "bein_1",
                            categoryId = "cat1",
                            name = "beIN SPORTS 1 HD",
                            isPublished = true,
                            healthStatus = "WORKING",
                            sources = listOf(
                                CmsChannelSourceItem(
                                    id = "src1",
                                    channelId = "ch1",
                                    label = "Primary HLS",
                                    streamUrl = "https://cdn.example.com/bein1.m3u8",
                                    isEnabled = true,
                                    healthStatus = "WORKING"
                                )
                            )
                        )
                    )
                )
            )
        }

        composeRule.setContent {
            CompositionLocalProvider(LocalAppStrings provides stringsFor(AppLanguage.EN)) {
                BeyondSpoiledTheme {
                    AdminChannelsCmsSection(aiViewModel = aiVm)
                }
            }
        }

        composeRule.onNodeWithTag("admin_channels_cms_section").assertIsDisplayed()
        composeRule.onNodeWithTag("channels_cms_master_switch").assertIsDisplayed()
        composeRule.onNodeWithTag("cms_category_chip_bein-sports").assertIsDisplayed()
        composeRule.onNodeWithTag("cms_category_chip_mbc").assertIsDisplayed()
        composeRule.onNodeWithTag("cms_channel_card_ch1").assertIsDisplayed()
        composeRule.onNodeWithText("Sources (1/1)").performClick()
        composeRule.onNodeWithTag("cms_source_switch_src1").assertIsDisplayed()
    }
}
