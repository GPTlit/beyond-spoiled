package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.example.live.data.models.MatchHighlightClip
import com.example.prefs.AppLanguage
import com.example.prefs.LocalAppStrings
import com.example.prefs.stringsFor
import com.example.ui.search.UniversalSearchScreen
import com.example.ui.theme.BeyondSpoiledTheme
import com.example.ui.video.BeyondVideoWatchScreen
import com.example.video.BeyondVideoItem
import com.example.video.BeyondVideoRepository
import com.example.video.BeyondVideoStrings
import com.example.video.SelectedPlayableStream
import com.example.video.VideoResolutionError
import com.example.video.VideoSearchPage
import com.example.video.VideoStreamFormat
import com.example.video.VideoWatchDetails
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class BeyondVideoAndSmoothnessTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class LocalMockVideoServer(
        private val handler: (path: String, body: String) -> Pair<Int, String>
    ) : AutoCloseable {
        private val serverSocket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        @Volatile private var running = true
        val port: Int get() = serverSocket.localPort
        val baseUrl: String get() = "http://127.0.0.1:$port"

        private val worker = Thread {
            while (running) {
                try {
                    val socket = serverSocket.accept()
                    Thread {
                        socket.use { s ->
                            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                            val requestLine = reader.readLine().orEmpty()
                            val path = requestLine.split(" ").getOrNull(1).orEmpty()
                            var contentLen = 0
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (line.isEmpty()) break
                                if (line.startsWith("Content-Length:", ignoreCase = true)) {
                                    contentLen = line.substringAfter(":").trim().toIntOrNull() ?: 0
                                }
                            }
                            val bodyChars = CharArray(contentLen)
                            var read = 0
                            while (read < contentLen) {
                                val n = reader.read(bodyChars, read, contentLen - read)
                                if (n <= 0) break
                                read += n
                            }
                            val bodyStr = String(bodyChars, 0, read)
                            val (statusCode, respBody) = handler(path, bodyStr)
                            val bytes = respBody.toByteArray(Charsets.UTF_8)
                            val contentType = if (respBody.trimStart().startsWith("<")) {
                                "text/html; charset=utf-8"
                            } else {
                                "application/json; charset=utf-8"
                            }
                            val headers = "HTTP/1.1 $statusCode OK\r\nContent-Type: $contentType\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                            s.getOutputStream().write(headers.toByteArray(Charsets.UTF_8))
                            s.getOutputStream().write(bytes)
                            s.getOutputStream().flush()
                        }
                    }.start()
                } catch (_: Throwable) {
                    if (!running) break
                }
            }
        }.apply { isDaemon = true; start() }

        override fun close() {
            running = false
            runCatching { serverSocket.close() }
        }
    }

    @Test
    fun `video repository searches parses pagination and sanitizes external brand text`() = runBlocking {
        val searchPayload = JSONObject().apply {
            put("contents", JSONObject().apply {
                put("twoColumnSearchResultsRenderer", JSONObject().apply {
                    put("primaryContents", JSONObject().apply {
                        put("sectionListRenderer", JSONObject().apply {
                            put("contents", JSONArray().apply {
                                put(JSONObject().apply {
                                    put("itemSectionRenderer", JSONObject().apply {
                                        put("contents", JSONArray().apply {
                                            put(JSONObject().apply {
                                                put("videoRenderer", JSONObject().apply {
                                                    put("videoId", "dQw4w9WgXcQ")
                                                    put("title", JSONObject().put("simpleText", "Real Madrid vs Arsenal - Official Highlights on YouTube"))
                                                    put("ownerText", JSONObject().apply {
                                                        put("runs", JSONArray().put(
                                                            JSONObject().put("text", "UEFA Champions YouTube")
                                                                .put("navigationEndpoint", JSONObject().put("browseEndpoint", JSONObject().put("browseId", "UC123456")))
                                                        ))
                                                    })
                                                    put("lengthText", JSONObject().put("simpleText", "12:08"))
                                                    put("shortViewCountText", JSONObject().put("simpleText", "2.4M views"))
                                                    put("publishedTimeText", JSONObject().put("simpleText", "3 hours ago"))
                                                    put("thumbnail", JSONObject().put("thumbnails", JSONArray().put(
                                                        JSONObject().put("url", "https://i.ytimg.com/vi/dQw4w9WgXcQ/hq720.jpg").put("width", 1280).put("height", 720)
                                                    )))
                                                })
                                            })
                                        })
                                    })
                                })
                                put(JSONObject().apply {
                                    put("continuationItemRenderer", JSONObject().put("continuationEndpoint",
                                        JSONObject().put("continuationCommand", JSONObject().put("token", "next_search_tok_1"))
                                    ))
                                })
                            })
                        })
                    })
                })
            })
        }

        val searchCalls = AtomicInteger(0)
        LocalMockVideoServer { path, _ ->
            if (path.startsWith("/youtubei/v1/search")) {
                searchCalls.incrementAndGet()
                200 to searchPayload.toString()
            } else {
                404 to "{}"
            }
        }.use { server ->
            val nowMs = AtomicLong(1_000_000L)
            val repo = BeyondVideoRepository(
                client = OkHttpClient.Builder().readTimeout(5, TimeUnit.SECONDS).build(),
                baseUrl = server.baseUrl,
                clockMs = { nowMs.get() }
            )

            val page = repo.searchVideos("Real Madrid highlights")
            assertEquals(1, page.items.size)
            assertEquals("next_search_tok_1", page.continuationToken)
            val item = page.items.first()
            assertEquals("dQw4w9WgXcQ", item.videoId)
            assertEquals("12:08", item.durationLabel)
            assertEquals(728L, item.durationSeconds)
            assertFalse(item.title.contains("YouTube", ignoreCase = true))
            assertFalse(item.channelName.contains("YouTube", ignoreCase = true))

            // Second call inside TTL must use memory cache (no duplicate network hit)
            val cached = repo.searchVideos("Real Madrid highlights")
            assertEquals(1, cached.items.size)
            assertEquals(1, searchCalls.get())
        }
    }

    @Test
    fun `video repository resolves multi client fallback stream refresh comments pagination and error states`() = runBlocking {
        val playerCalls = AtomicInteger(0)
        val commentsCalls = AtomicInteger(0)
        val nowSec = 2_000_000L
        val clockMs = AtomicLong((nowSec - 1_000L) * 1000L)

        fun buildNextInitial(): String = JSONObject().apply {
            put("contents", JSONObject().apply {
                put("twoColumnWatchNextResults", JSONObject().apply {
                    put("results", JSONObject().put("results", JSONObject().put("contents", JSONArray().apply {
                        put(JSONObject().put("videoSecondaryInfoRenderer", JSONObject().apply {
                            put("owner", JSONObject().put("videoOwnerRenderer", JSONObject().apply {
                                put("subscriberCountText", JSONObject().put("simpleText", "4.2M subscribers"))
                                put("thumbnail", JSONObject().put("thumbnails", JSONArray().put(
                                    JSONObject().put("url", "https://example.com/avatar.jpg").put("width", 176)
                                )))
                            }))
                            put("attributedDescription", JSONObject().put("content", "Watch full match highlights on YouTube and Beyond."))
                        }))
                        put(JSONObject().put("itemSectionRenderer", JSONObject().apply {
                            put("sectionIdentifier", "comment-item-section")
                            put("contents", JSONArray().put(
                                JSONObject().put("continuationItemRenderer", JSONObject().put("continuationEndpoint",
                                    JSONObject().put("continuationCommand", JSONObject().put("token", "cmt_page_1_tok"))
                                ))
                            ))
                        }))
                    })))
                    put("secondaryResults", JSONObject().put("secondaryResults", JSONObject().put("results", JSONArray().apply {
                        put(JSONObject().put("compactVideoRenderer", JSONObject().apply {
                            put("videoId", "abc12345678")
                            put("title", JSONObject().put("simpleText", "Extended Post-Match Analysis"))
                            put("longBylineText", JSONObject().put("simpleText", "Football Focus"))
                            put("lengthText", JSONObject().put("simpleText", "05:30"))
                            put("shortViewCountText", JSONObject().put("simpleText", "120K views"))
                        }))
                    })))
                })
            })
        }.toString()

        fun buildCommentsPage(pageIdx: Int): String = JSONObject().apply {
            put("onResponseReceivedEndpoints", JSONArray().apply {
                if (pageIdx == 1) {
                    put(JSONObject().put("reloadContinuationItemsCommand", JSONObject().apply {
                        put("continuationItems", JSONArray().apply {
                            put(JSONObject().put("commentThreadRenderer", JSONObject().put("commentViewModel", JSONObject().apply {
                                put("commentViewModel", JSONObject().put("commentKey", "cmt_key_1"))
                            })))
                            put(JSONObject().put("continuationItemRenderer", JSONObject().put("continuationEndpoint",
                                JSONObject().put("continuationCommand", JSONObject().put("token", "cmt_page_2_tok"))
                            )))
                        })
                    }))
                } else {
                    put(JSONObject().put("appendContinuationItemsAction", JSONObject().apply {
                        put("continuationItems", JSONArray().apply {
                            put(JSONObject().put("commentThreadRenderer", JSONObject().put("commentRenderer", JSONObject().apply {
                                put("commentId", "cmt_classic_2")
                                put("authorText", JSONObject().put("simpleText", "@ClassicFan"))
                                put("contentText", JSONObject().put("runs", JSONArray().put(JSONObject().put("text", "What a strike!"))))
                                put("publishedTimeText", JSONObject().put("runs", JSONArray().put(JSONObject().put("text", "1 hour ago"))))
                                put("voteCount", JSONObject().put("simpleText", "45"))
                            })))
                        })
                    }))
                }
            })
            if (pageIdx == 1) {
                put("frameworkUpdates", JSONObject().put("entityBatchUpdate", JSONObject().put("mutations", JSONArray().put(
                    JSONObject().put("payload", JSONObject().put("commentEntityPayload", JSONObject().apply {
                        put("properties", JSONObject().apply {
                            put("commentId", "cmt_key_1")
                            put("content", JSONObject().put("content", "Unbelievable goal in stoppage time!"))
                            put("publishedTime", "2 hours ago")
                        })
                        put("author", JSONObject().apply {
                            put("displayName", "@SoccerAnalyst")
                            put("avatarThumbnailUrl", "https://example.com/a1.jpg")
                        })
                        put("toolbar", JSONObject().put("likeCountNotliked", "1.2K"))
                    }))
                ))))
            }
        }.toString()

        LocalMockVideoServer { path, body ->
            when {
                path.startsWith("/youtubei/v1/player") -> {
                    val callNum = playerCalls.incrementAndGet()
                    val bodyJson = JSONObject(body)
                    val vid = bodyJson.optString("videoId")
                    if (vid == "priv1234567") {
                        return@LocalMockVideoServer 200 to JSONObject().apply {
                            put("playabilityStatus", JSONObject().put("status", "LOGIN_REQUIRED").put("reason", "This is a private video"))
                        }.toString()
                    }
                    if (vid == "age12345678") {
                        return@LocalMockVideoServer 200 to JSONObject().apply {
                            put("playabilityStatus", JSONObject().put("status", "ERROR").put("reason", "Sign in to confirm your age"))
                        }.toString()
                    }
                    // Client 1 returns LOGIN_REQUIRED, Client 2 succeeds with refreshed URL when called again
                    if (callNum == 1) {
                        200 to JSONObject().apply {
                            put("playabilityStatus", JSONObject().put("status", "UNPLAYABLE").put("reason", "Client unsupported"))
                        }.toString()
                    } else {
                        val ver = callNum
                        200 to JSONObject().apply {
                            put("playabilityStatus", JSONObject().put("status", "OK"))
                            put("videoDetails", JSONObject().apply {
                                put("videoId", vid)
                                put("title", "Champions League Final Highlights | YouTube")
                                put("author", "Champions Official")
                                put("lengthSeconds", "610")
                                put("viewCount", "1500000")
                            })
                            put("streamingData", JSONObject().apply {
                                put("adaptiveFormats", JSONArray().apply {
                                    put(JSONObject().put("itag", 137).put("url", "https://cdn.example.com/v1080_$ver.mp4?expire=$nowSec").put("mimeType", "video/mp4; codecs=\"avc1\"").put("height", 1080).put("bitrate", 4_000_000))
                                    put(JSONObject().put("itag", 136).put("url", "https://cdn.example.com/v720_$ver.mp4?expire=$nowSec").put("mimeType", "video/mp4; codecs=\"avc1\"").put("height", 720).put("bitrate", 2_000_000))
                                    put(JSONObject().put("itag", 140).put("url", "https://cdn.example.com/a140_$ver.m4a?expire=$nowSec").put("mimeType", "audio/mp4; codecs=\"mp4a\"").put("bitrate", 128_000).put("audioTrack", JSONObject().put("id", "en.4").put("displayName", "English (original)")))
                                })
                                put("formats", JSONArray().put(
                                    JSONObject().put("itag", 18).put("url", "https://cdn.example.com/m360_$ver.mp4?expire=$nowSec").put("mimeType", "video/mp4").put("height", 360).put("bitrate", 500_000)
                                ))
                            })
                            put("captions", JSONObject().put("playerCaptionsTracklistRenderer", JSONObject().put("captionTracks", JSONArray().put(
                                JSONObject().put("languageCode", "en").put("baseUrl", "https://example.com/timedtext?v=$vid&lang=en").put("name", JSONObject().put("simpleText", "English"))
                            ))))
                        }.toString()
                    }
                }
                path.startsWith("/youtubei/v1/next") -> {
                    val reqJson = JSONObject(body)
                    val tok = reqJson.optString("continuation")
                    when (tok) {
                        "cmt_page_1_tok" -> {
                            commentsCalls.incrementAndGet()
                            200 to buildCommentsPage(1)
                        }
                        "cmt_page_2_tok" -> {
                            commentsCalls.incrementAndGet()
                            200 to buildCommentsPage(2)
                        }
                        else -> 200 to buildNextInitial()
                    }
                }
                else -> 404 to "{}"
            }
        }.use { server ->
            val repo = BeyondVideoRepository(
                client = OkHttpClient.Builder().readTimeout(5, TimeUnit.SECONDS).build(),
                baseUrl = server.baseUrl,
                clockMs = { clockMs.get() }
            )

            // 1. Multi-client fallback & sanitized metadata & VTT captions & related & comments token
            val details = repo.resolveWatchDetails("vid12345678")
            assertEquals(null, details.playabilityError)
            assertFalse(details.title.contains("YouTube", ignoreCase = true))
            assertFalse(details.description.contains("YouTube", ignoreCase = true))
            assertEquals(2, details.videoOnlyStreams.size)
            assertEquals(1, details.subtitles.size)
            assertTrue(details.subtitles.first().vttUrl.contains("fmt=vtt"))
            assertEquals(1, details.relatedVideos.size)
            assertEquals("cmt_page_1_tok", details.initialCommentsToken)

            // 2. Quality cap selection chooses 720p on mid/low tier when maxHeightPx = 720
            val capped = BeyondVideoRepository.selectPlayableSource(details, maxHeightPx = 720)
            assertTrue(capped is SelectedPlayableStream.AdaptiveMerged)
            assertEquals(720, (capped as SelectedPlayableStream.AdaptiveMerged).video.height)

            // 3. Cached hit within safety buffer does not trigger player API again
            val callsBeforeCacheHit = playerCalls.get()
            repo.resolveWatchDetails("vid12345678", forceRefresh = false)
            assertEquals(callsBeforeCacheHit, playerCalls.get())

            // 4. Force refresh (on 403/410) fetches fresh URL
            val refreshed = repo.resolveWatchDetails("vid12345678", forceRefresh = true)
            assertTrue(playerCalls.get() > callsBeforeCacheHit)
            val refreshedUrl = refreshed.videoOnlyStreams.first().url
            assertTrue(refreshedUrl != details.videoOnlyStreams.first().url)

            // 5. Real paginated comments (entity payload page 1 + classic renderer page 2)
            val cPage1 = repo.loadVideoComments("vid12345678", details.initialCommentsToken!!)
            assertEquals(1, cPage1.comments.size)
            assertEquals("@SoccerAnalyst", cPage1.comments.first().authorName)
            assertEquals("Unbelievable goal in stoppage time!", cPage1.comments.first().text)
            assertEquals("cmt_page_2_tok", cPage1.continuationToken)

            val cPage2 = repo.loadVideoComments("vid12345678", cPage1.continuationToken!!)
            assertEquals(1, cPage2.comments.size)
            assertEquals("@ClassicFan", cPage2.comments.first().authorName)
            assertEquals("What a strike!", cPage2.comments.first().text)

            // 6. Private & Age-Restricted error states mapped accurately
            val privDetails = repo.resolveWatchDetails("priv1234567")
            assertTrue(privDetails.playabilityError is VideoResolutionError.PrivateVideo)
            val ageDetails = repo.resolveWatchDetails("age12345678")
            assertTrue(ageDetails.playabilityError is VideoResolutionError.AgeRestricted)
        }
    }

    @Test
    fun `universal search displays videos scope results without exposing external brand or stream urls`() {
        val sampleVideo = BeyondVideoItem(
            videoId = "xyz98765432",
            title = "El Clasico Last Minute Winner Goal",
            channelName = "Beyond Sports Highlights",
            thumbnailUrl = "https://i.ytimg.com/vi/xyz98765432/hqdefault.jpg",
            durationLabel = "04:19",
            durationSeconds = 259L,
            viewCountText = "910K views"
        )
        var clickedVideo: BeyondVideoItem? = null

        composeRule.setContent {
            CompositionLocalProvider(LocalAppStrings provides stringsFor(AppLanguage.EN)) {
                BeyondSpoiledTheme {
                    UniversalSearchScreen(
                        allItems = emptyList(),
                        onItemClick = {},
                        onSearchVideos = { q, _ ->
                            if (q.isNotBlank()) VideoSearchPage(items = listOf(sampleVideo), continuationToken = "more_tok")
                            else VideoSearchPage()
                        },
                        onLoadSuggestedVideos = { listOf(sampleVideo) },
                        onVideoClick = { clickedVideo = it }
                    )
                }
            }
        }

        // Videos filter chip & suggested video card appear cleanly
        composeRule.onNodeWithTag("search_chip_videos").assertIsDisplayed()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("El Clasico Last Minute Winner Goal", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("beyond_video_card_${sampleVideo.videoId}").assertIsDisplayed()
        composeRule.onNodeWithText("04:19", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("YouTube", substring = true, ignoreCase = true).assertDoesNotExist()
        composeRule.onNodeWithText("googlevideo", substring = true, ignoreCase = true).assertDoesNotExist()

        // Filter to VIDEOS and search query
        composeRule.onNodeWithTag("search_chip_videos").performClick()
        composeRule.onNodeWithTag("search_text_field").performTextInput("El Clasico")
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithTag("beyond_video_card_${sampleVideo.videoId}")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("beyond_video_card_${sampleVideo.videoId}").performClick()
        assertNotNull(clickedVideo)
        assertEquals(sampleVideo.videoId, clickedVideo?.videoId)
    }

    @Test
    fun `full page beyond video watch screen renders player controls related videos and real paginated comments cleanly in AR EN FR`() {
        val enVideoStrings = BeyondVideoStrings.forLanguage(AppLanguage.EN)
        val arVideoStrings = BeyondVideoStrings.forLanguage(AppLanguage.AR)
        val frVideoStrings = BeyondVideoStrings.forLanguage(AppLanguage.FR)
        assertFalse(enVideoStrings.loadingStreamLabel.contains("YouTube", ignoreCase = true))
        assertTrue(arVideoStrings.commentsHeader.isNotBlank())
        assertTrue(frVideoStrings.relatedVideosHeader.isNotBlank())

        LocalMockVideoServer { path, body ->
            when {
                path.startsWith("/youtubei/v1/player") -> {
                    200 to JSONObject().apply {
                        put("playabilityStatus", JSONObject().put("status", "OK"))
                        put("videoDetails", JSONObject().apply {
                            put("videoId", "wat12345678")
                            put("title", "Barcelona 4-0 Highlights")
                            put("author", "Football Channel")
                            put("lengthSeconds", "240")
                        })
                        put("streamingData", JSONObject().apply {
                            put("formats", JSONArray().put(
                                JSONObject().put("itag", 18)
                                    .put("url", "https://hidden-stream.googlevideo.com/videoplayback?id=secret")
                                    .put("mimeType", "video/mp4")
                                    .put("height", 360)
                            ))
                        })
                    }.toString()
                }
                path.startsWith("/youtubei/v1/next") -> {
                    val req = JSONObject(body)
                    if (req.optString("continuation") == "watch_cmt_tok") {
                        200 to JSONObject().apply {
                            put("onResponseReceivedEndpoints", JSONArray().put(
                                JSONObject().put("reloadContinuationItemsCommand", JSONObject().put("continuationItems", JSONArray().put(
                                    JSONObject().put("commentThreadRenderer", JSONObject().put("commentRenderer", JSONObject().apply {
                                        put("commentId", "extracted_cmt_99")
                                        put("authorText", JSONObject().put("simpleText", "@BarcaFan"))
                                        put("contentText", JSONObject().put("runs", JSONArray().put(JSONObject().put("text", "Incredible team performance!"))))
                                        put("publishedTimeText", JSONObject().put("runs", JSONArray().put(JSONObject().put("text", "30 minutes ago"))))
                                    }))
                                )))
                            ))
                        }.toString()
                    } else {
                        200 to JSONObject().apply {
                            put("contents", JSONObject().put("twoColumnWatchNextResults", JSONObject().apply {
                                put("results", JSONObject().put("results", JSONObject().put("contents", JSONArray().apply {
                                    put(JSONObject().put("videoSecondaryInfoRenderer", JSONObject().apply {
                                        put("attributedDescription", JSONObject().put("content", "Full match recap and tactical analysis."))
                                    }))
                                    put(JSONObject().put("itemSectionRenderer", JSONObject().apply {
                                        put("sectionIdentifier", "comment-item-section")
                                        put("contents", JSONArray().put(
                                            JSONObject().put("continuationItemRenderer", JSONObject().put("continuationEndpoint",
                                                JSONObject().put("continuationCommand", JSONObject().put("token", "watch_cmt_tok"))
                                            ))
                                        ))
                                    }))
                                })))
                                put("secondaryResults", JSONObject().put("secondaryResults", JSONObject().put("results", JSONArray().put(
                                    JSONObject().put("compactVideoRenderer", JSONObject().apply {
                                        put("videoId", "rel99887766")
                                        put("title", JSONObject().put("simpleText", "Post Match Interviews"))
                                        put("longBylineText", JSONObject().put("simpleText", "Sports Desk"))
                                        put("lengthText", JSONObject().put("simpleText", "03:45"))
                                    })
                                ))))
                            }))
                        }.toString()
                    }
                }
                else -> 404 to "{}"
            }
        }.use { server ->
            val testRepo = BeyondVideoRepository(
                client = OkHttpClient.Builder().readTimeout(5, TimeUnit.SECONDS).build(),
                baseUrl = server.baseUrl
            )
            val initialVideo = BeyondVideoItem(
                videoId = "wat12345678",
                title = "Barcelona 4-0 Highlights",
                channelName = "Football Channel",
                thumbnailUrl = "https://i.ytimg.com/vi/wat12345678/hqdefault.jpg",
                durationLabel = "04:00",
                durationSeconds = 240L
            )
            val sampleClip = MatchHighlightClip(
                id = "clip_1",
                title = "Barcelona 4-0 Highlights",
                videoUrl = "https://www.youtube.com/watch?v=wat12345678",
                youtubeVideoId = "wat12345678",
                durationLabel = "04:00"
            )

            composeRule.setContent {
                CompositionLocalProvider(LocalAppStrings provides stringsFor(AppLanguage.AR)) {
                    BeyondSpoiledTheme {
                        BeyondVideoWatchScreen(
                            initialVideo = initialVideo,
                            matchTitle = "Barcelona vs Real Madrid",
                            matchClips = listOf(sampleClip),
                            activeClipId = "clip_1",
                            onBack = {},
                            videoRepository = testRepo
                        )
                    }
                }
            }

            composeRule.onNodeWithTag("beyond_video_watch_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("beyond_player_play_pause").assertIsDisplayed()
            composeRule.onNodeWithTag("beyond_player_speed_pill").assertIsDisplayed()
            composeRule.onNodeWithTag("beyond_player_tab_clips").assertIsDisplayed()
            composeRule.onNodeWithTag("beyond_player_tab_comments").assertIsDisplayed()

            // Wait for extracted comments & related videos to populate asynchronously
            composeRule.waitUntil(timeoutMillis = 4_000) {
                composeRule.onAllNodesWithText("Post Match Interviews", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }

            // Scroll to comments section and verify extracted comment appears & local posting works
            composeRule.onNodeWithTag("beyond_watch_scroll_feed")
                .performScrollToNode(hasTestTag("beyond_player_comment_input"))
            composeRule.waitUntil(timeoutMillis = 3_000) {
                composeRule.onAllNodesWithText("Incredible team performance!", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("beyond_player_comment_input").performTextInput("Vamos!!")
            composeRule.onNodeWithTag("beyond_player_comment_post").performClick()
            composeRule.onAllNodesWithText("Vamos!!").onFirst().assertIsDisplayed()

            // Ensure zero exposure of internal engine/provider/stream URLs
            composeRule.onNodeWithText("YouTube", substring = true, ignoreCase = true).assertDoesNotExist()
            composeRule.onNodeWithText("googlevideo", substring = true, ignoreCase = true).assertDoesNotExist()
            composeRule.onNodeWithText("NewPipe", substring = true, ignoreCase = true).assertDoesNotExist()
            composeRule.onNodeWithText("yt-dlp", substring = true, ignoreCase = true).assertDoesNotExist()
        }
    }
}
