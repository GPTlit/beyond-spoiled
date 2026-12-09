package com.example

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.beyond.ai.AiAssistantClient
import com.example.beyond.ai.AiChangeProposal
import com.example.beyond.ai.AiChatMessage
import com.example.beyond.ai.AiCitation
import com.example.beyond.ai.AiProviderAutoDetector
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
    fun `auto detector builds unified all-in-one config directly from pasted key`() {
        val gemini = AiProviderAutoDetector.buildUnifiedProviderDraft("AIzaSyDummyKey123456")
        assertEquals("gemini", gemini.vendor)
        assertEquals("gemini-3.5-flash-lite", gemini.modelId)
        assertEquals("AI_LLM", gemini.providerKind)
        assertTrue(gemini.isDefault)
        assertTrue(gemini.capabilities.containsAll(listOf("text", "vision", "tools", "image_gen", "audio", "video")))

        val quotedGemini = AiProviderAutoDetector.detectFromKey("  \"AIzaSyQuotedKey\"  ")
        assertEquals("gemini", quotedGemini.vendor)
        assertTrue(quotedGemini.isConfident)

        val envPrefixedGemini = AiProviderAutoDetector.detectFromKey("GEMINI_API_KEY=\"AIzaSyEnvPrefixed\"")
        assertEquals("gemini", envPrefixedGemini.vendor)
        assertTrue(envPrefixedGemini.isConfident)
        assertEquals("AIzaSyEnvPrefixed", AiProviderAutoDetector.normalizeApiKey("GEMINI_API_KEY=\"AIzaSyEnvPrefixed\""))

        val lowercaseGemini = AiProviderAutoDetector.detectFromKey("aizaSyLowercaseKey")
        assertEquals("gemini", lowercaseGemini.vendor)
        assertTrue(lowercaseGemini.isConfident)

        val unknownPrefix = AiProviderAutoDetector.detectFromKey("random-unrecognized-token-123")
        assertFalse(unknownPrefix.isConfident)
        assertFalse(unknownPrefix.vendor == "openai")

        val claude = AiProviderAutoDetector.detectFromKey("sk-ant-api03-test")
        assertEquals("anthropic", claude.vendor)
        assertTrue(claude.isConfident)

        val openai = AiProviderAutoDetector.detectFromKey("sk-proj-testkey")
        assertEquals("openai", openai.vendor)
        assertTrue(openai.isConfident)

        val groq = AiProviderAutoDetector.detectFromKey("gsk_testkey")
        assertEquals("openai_compatible", groq.vendor)
        assertTrue(groq.isConfident)

        val openRouter = AiProviderAutoDetector.detectFromKey("sk-or-v1-test")
        assertEquals("openai_compatible", openRouter.vendor)
        assertTrue(openRouter.isConfident)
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
                        modelId = "gemini-3.5-flash-lite",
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
                        modelUsed = "gemini-3.5-flash-lite",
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

        // Tap Add API opens providers modal without AI_IMAGE/AI_VIDEO modality split
        composeRule.onNodeWithTag("add_api_button").performClick()
        composeRule.onNodeWithText("AI & Custom APIs").assertIsDisplayed()
        composeRule.onNodeWithTag("provider_modal_add_new").performClick()
        composeRule.onNodeWithTag("provider_apikey_input").assertIsDisplayed()
        composeRule.onNodeWithTag("provider_save_button").assertIsDisplayed()
        composeRule.onNodeWithText("AI IMAGE").assertDoesNotExist()
        composeRule.onNodeWithText("AI VIDEO").assertDoesNotExist()
    }

    @Test
    fun `empty AI workspace shows single-step paste API key card`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val aiVm = BeyondAiViewModel(app)
        aiVm.repository.updateWorkspace { AiWorkspaceState() }

        composeRule.setContent {
            CompositionLocalProvider(LocalAppStrings provides stringsFor(AppLanguage.EN)) {
                BeyondSpoiledTheme {
                    AdminAiAssistantScreen(aiViewModel = aiVm)
                }
            }
        }

        composeRule.onNodeWithTag("ai_quick_key_input").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_quick_save_button").assertIsDisplayed()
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
        composeRule.onNodeWithTag("cms_open_categorizer_button").assertIsDisplayed()
        composeRule.onNodeWithTag("cms_category_chip_bein-sports").assertIsDisplayed()
        composeRule.onNodeWithTag("cms_category_chip_mbc").assertIsDisplayed()
        composeRule.onNodeWithTag("cms_channel_card_ch1").assertIsDisplayed()
        composeRule.onNodeWithText("Sources (1/1)").performClick()
        composeRule.onNodeWithTag("cms_source_switch_src1").assertIsDisplayed()
    }

    @Test
    fun `cms state round-trips category image_url and suppressed channels`() {
        val json = JSONObject(
            """
            {
              "channelsMasterEnabled": true,
              "channelsCmsVersion": 12,
              "channelCategories": [
                {
                  "id": "cat_bein",
                  "name": "beIN SPORTS",
                  "slug": "bein-sports",
                  "display_order": 1,
                  "is_enabled": true,
                  "image_url": "https://cdn.example.com/categories/bein.png"
                }
              ],
              "publishedChannels": [],
              "suppressedChannelKeys": ["legacy_bein_1", "legacy_ssc_2"],
              "suppressedChannelNames": ["Legacy Channel"]
            }
            """.trimIndent()
        )

        val parsed = SupabaseBusinessClient.parseCmsLiveChannelsState(json)
        assertEquals("https://cdn.example.com/categories/bein.png", parsed.categories.first().imageUrl)
        assertEquals(listOf("legacy_bein_1", "legacy_ssc_2"), parsed.suppressedChannelKeys)
        assertEquals(listOf("Legacy Channel"), parsed.suppressedChannelNames)

        val roundTripped = SupabaseBusinessClient.parseCmsLiveChannelsState(
            SupabaseBusinessClient.serializeCmsLiveChannelsState(parsed)
        )
        assertEquals(parsed, roundTripped)
    }

    @Test
    fun `channel category grouper strictly isolates categories respects display order and hides suppressed channels`() {
        assertEquals("beIN SPORTS", com.example.live.domain.usecases.ChannelCategoryGrouper.inferSimilarityCategory("beIN SPORTS 1 HD"))
        assertEquals("MBC", com.example.live.domain.usecases.ChannelCategoryGrouper.inferSimilarityCategory("MBC 2 HD"))
        assertEquals("SSC", com.example.live.domain.usecases.ChannelCategoryGrouper.inferSimilarityCategory("SSC Sports 1"))

        val cmsState = CmsLiveChannelsState(
            channelsMasterEnabled = true,
            channelsCmsVersion = 4,
            categories = listOf(
                com.example.beyond.business.CmsCategoryConfig(
                    id = "cat_bein",
                    name = "beIN SPORTS",
                    slug = "bein-sports",
                    displayOrder = 1,
                    isEnabled = true,
                    imageUrl = "https://cdn.example.com/bein.png"
                ),
                com.example.beyond.business.CmsCategoryConfig(
                    id = "cat_mbc",
                    name = "MBC",
                    slug = "mbc",
                    displayOrder = 2,
                    isEnabled = true
                )
            ),
            publishedChannels = listOf(
                com.example.beyond.business.CmsPublishedChannelConfig(
                    id = "ch_bein_2",
                    categoryId = "cat_bein",
                    categoryName = "beIN SPORTS",
                    name = "beIN SPORTS 2 HD",
                    slug = "bein_2",
                    sortOrder = 1,
                    sources = listOf(
                        com.example.beyond.business.CmsChannelSourceConfig(
                            id = "s2",
                            channelId = "ch_bein_2",
                            label = "Primary",
                            streamUrl = "https://cdn.example.com/bein2.m3u8"
                        )
                    )
                ),
                com.example.beyond.business.CmsPublishedChannelConfig(
                    id = "ch_bein_1",
                    categoryId = "cat_bein",
                    categoryName = "beIN SPORTS",
                    name = "beIN SPORTS 1 HD",
                    slug = "bein_1",
                    sortOrder = 2,
                    sources = listOf(
                        com.example.beyond.business.CmsChannelSourceConfig(
                            id = "s1",
                            channelId = "ch_bein_1",
                            label = "Primary",
                            streamUrl = "https://cdn.example.com/bein1.m3u8"
                        )
                    )
                ),
                com.example.beyond.business.CmsPublishedChannelConfig(
                    id = "ch_uncat",
                    categoryId = null,
                    categoryName = "Uncategorized",
                    name = "Removed Outside Channel",
                    slug = "removed_outside",
                    sortOrder = 1,
                    sources = listOf(
                        com.example.beyond.business.CmsChannelSourceConfig(
                            id = "s3",
                            channelId = "ch_uncat",
                            label = "Primary",
                            streamUrl = "https://cdn.example.com/outside.m3u8"
                        )
                    )
                )
            ),
            suppressedChannelKeys = listOf("suppressed_key"),
            suppressedChannelNames = listOf("Suppressed Channel")
        )

        val rawChannels = listOf(
            LiveChannel(
                id = "cms_ch_bein_2",
                providerId = com.example.live.domain.usecases.ChannelCategoryGrouper.CMS_PROVIDER_ID,
                name = "beIN SPORTS 2 HD",
                streamUrl = "https://cdn.example.com/bein2.m3u8",
                category = "beIN SPORTS"
            ),
            LiveChannel(
                id = "cms_ch_bein_1",
                providerId = com.example.live.domain.usecases.ChannelCategoryGrouper.CMS_PROVIDER_ID,
                name = "beIN SPORTS 1 HD",
                streamUrl = "https://cdn.example.com/bein1.m3u8",
                category = "beIN SPORTS"
            ),
            LiveChannel(
                id = "cms_ch_uncat",
                providerId = com.example.live.domain.usecases.ChannelCategoryGrouper.CMS_PROVIDER_ID,
                name = "Removed Outside Channel",
                streamUrl = "https://cdn.example.com/outside.m3u8",
                category = "Uncategorized"
            ),
            LiveChannel(
                id = "dir_suppressed",
                providerId = "prov_public_iptv_org",
                name = "Suppressed Channel",
                tvgId = "suppressed_key",
                streamUrl = "https://cdn.example.com/suppressed.m3u8",
                category = "General"
            ),
            LiveChannel(
                id = "dir_mbc1",
                providerId = "prov_public_iptv_org",
                name = "MBC 1",
                streamUrl = "https://cdn.example.com/mbc1.m3u8",
                category = "General"
            )
        )

        val visible = com.example.live.domain.usecases.ChannelCategoryGrouper.filterVisibleChannels(rawChannels, cmsState)
        assertFalse(visible.any { it.id == "dir_suppressed" })

        val directory = com.example.live.domain.usecases.ChannelCategoryGrouper.buildLiveDirectoryFolders(visible, cmsState)
        assertEquals(2, directory.folders.size)
        val beinFolder = directory.folders.first()
        assertEquals("beIN SPORTS", beinFolder.name)
        assertEquals("https://cdn.example.com/bein.png", beinFolder.imageUrl)
        // Sorted by sortOrder (beIN 2 at slot 1, beIN 1 at slot 2)
        assertEquals(listOf("cms_ch_bein_2", "cms_ch_bein_1"), beinFolder.channels.map { it.id })
        // Strict isolation: categorized channels must NOT leak outside into uncategorizedChannels
        assertTrue(directory.uncategorizedChannels.none { it.id in directory.categorizedChannelIds })
        assertFalse(directory.uncategorizedChannels.any { it.id == "cms_ch_bein_1" || it.id == "dir_mbc1" })
        // Explicitly removed CMS channel (categoryId == null) remains outside categories
        assertEquals(listOf("cms_ch_uncat"), directory.uncategorizedChannels.map { it.id })

        // When master switch is OFF, only CMS-activated channels stay visible
        val masterOffVisible = com.example.live.domain.usecases.ChannelCategoryGrouper.filterVisibleChannels(
            rawChannels,
            cmsState.copy(channelsMasterEnabled = false)
        )
        assertTrue(masterOffVisible.all { it.providerId == com.example.live.domain.usecases.ChannelCategoryGrouper.CMS_PROVIDER_ID })
        assertFalse(masterOffVisible.any { it.id == "dir_mbc1" })
    }

    @Test
    fun `clicking categorize channels opens full page editor with picture upload search and save`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val aiVm = BeyondAiViewModel(app)
        aiVm.repository.updateWorkspace {
            AiWorkspaceState(
                cmsBoard = CmsBoardSnapshot(
                    channelsMasterEnabled = true,
                    categories = listOf(
                        CmsCategoryItem(id = "cat1", slug = "bein-sports", name = "beIN SPORTS", displayOrder = 1, isEnabled = true)
                    ),
                    channels = listOf(
                        CmsChannelItem(
                            id = "ch1",
                            channelKey = "bein_1",
                            categoryId = "cat1",
                            name = "beIN SPORTS 1 HD",
                            isPublished = true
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

        composeRule.onNodeWithTag("cms_open_categorizer_button").performClick()
        composeRule.onNodeWithTag("cms_categorize_channels_page").assertIsDisplayed()
        composeRule.onNodeWithTag("categorizer_upload_picture_button").assertIsDisplayed()
        composeRule.onNodeWithTag("categorizer_name_input").assertIsDisplayed()
        composeRule.onNodeWithTag("categorizer_save_category_button").assertIsDisplayed()
        composeRule.onNodeWithTag("cms_categorize_channels_page")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("categorizer_search_input"))
        composeRule.onNodeWithTag("categorizer_search_input").assertIsDisplayed()
    }
}
