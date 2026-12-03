# Beyond Spoiled (BS) - Native Android Entertainment Super-App

**Beyond Spoiled** is a unified native Android entertainment platform uniting the core paradigms of **Stremio**, **Mangayomi**, **NewPipe**, **Free Media Heck Yeah (FMHY)**, and **StreamRIP** into a single, cohesive, dark-cinematic experience.

---

## Key Features

1. **Pixel-Perfect Streaming Home Experience**:
   - **Header**: Centered clean typography ("Beyond"), circular dark Cast button (`#242426`) with dialog, and circular medium-gray profile avatar (`#48484A`, initials "SM") opening the Super-App Provider Manager.
   - **Section 1 - Continue Watching on Beyond**: Landscape carousel (aspect ratio ~1.43:1) featuring authentic artwork for *Severance* and *Ted Lasso*, precise progress bars (white played, muted gray-blue remaining), episode metadata, and 3-dot overflow options sheet.
   - **Section 2 - Great Movies Now on Beyond**: Portrait poster cards (aspect ratio ~0.67:1, 2:3) for *Going the Distance*, *I, Robot*, *The Sixth Sense*, and *Slow Horses* with "Leaving Saturday" bottom overlays.
   - **Section 3 - Top 10 Downloads**: Ranked cards displaying bold white ranking numbers (1, 2, 3, 4) in the top-left corner, and centered genre badges (*Comedy*, *Thriller*, etc.).
   - **Fixed Bottom Navigation Bar**: Dark charcoal (`#1B1B1B`) with 5 outline navigation items:
     - **Home** (House outline)
     - **Movies** (Filmstrip outline)
     - **Search** (Magnifying glass outline)
     - **Downloads** (Download arrow to line outline)
     - **Anime** (Stylized letter A with sparkle/star outline)

2. **Unified Provider & Media Subsystems**:
   - **Stremio Engine & Add-ons Manager**:
     - Dedicated top header **Add-ons button** (puzzle piece) and Profile access.
     - Live Stremio protocol JSON client (`/manifest.json`, `/catalog/...`, `/meta/...`, `/stream/...`).
     - Installed Add-ons manager: Cinemeta, WatchHub, Anime Kitsu, OpenSubtitles v3.
     - Community Directory: Torrentio, Cyberflix, The Movie Database (TMDB).
     - **Custom URL / GitHub Add-on Loader**: Paste any public HTTPS or `stremio://` manifest URL to install custom add-ons with live validation.
     - Real-time stream discovery: resolves 4K, 1080p, 720p streams and external links for playback in AndroidX Media3 ExoPlayer.
   - **Mangayomi Core**: Manga/Manhwa/Comics reader with Vertical Webtoon and RTL Manga reading mode toggles.
   - **NewPipe Extractor**: Background media playback, audio-only extraction, and playlist support.
   - **FMHY (Free Media Heck Yeah) Directory**: Built-in curated resource browser with search and browser intent launching.
   - **StreamRIP Connector**: External lossless audio integration status.

3. **AndroidX Media3 Playback Engine**:
   - Native ExoPlayer integration with playback controls, progress scrubbing, speed adjustments, and back navigation.

4. **Persistence & Data Layer**:
   - **Room Database**: Persistent watch progress (`watch_progress` table) and bookmarks (`bookmarks` table).
   - **StateFlow & Coroutines**: Reactive UI updates following MVVM architecture.

---

## Requirements & Building

- **Android Studio**: Android Studio Ladybug (2024.2.1+) or newer
- **JDK**: Java 17 or Java 21
- **Android SDK**: Compile SDK 36, Target SDK 36, Minimum SDK 24
- **Build System**: Gradle Kotlin DSL (`build.gradle.kts`)

### How to Build & Run in Android Studio
1. Open Android Studio and select **File > Open**, then choose this project root directory.
2. Allow Gradle to sync dependencies.
3. Select an Android device or emulator running API 24 or higher.
4. Click **Run > Run 'app'** (`Shift + F10`).

### Running Tests
To run unit and Robolectric tests from the command line:
```bash
gradle :app:testDebugUnitTest
```
Or right-click the `app/src/test/java` directory in Android Studio and select **Run 'Tests in 'example''**.

---

## Hybrid Supabase Live TV & Football Architecture

Beyond uses a hybrid off-device Supabase backend (`/supabase/`) for heavy Live TV and Football workloads while keeping playback fast, local, and battery-friendly:

1. **Priority Channels Stored Locally (`<= 350`)**: `beIN SPORTS`, `Thmanyah`, `SuperSport`, `ESPN Africa`, `SSC`, `Al Kass`, `Abu Dhabi Sports`, `Dubai Sports`, `MBC1/2/3/Action/Max/Drama`, `NBC`, `Al Jazeera`, `BBC`, `CNN`, `CNBC`, `CBC`, `National Geographic`, and `Alwan Al Arabiya`.
2. **Full ~24,000-Channel Public Directory in Supabase**: Aggregated, EPG-enriched, and health-checked off-device via Edge Functions (`sync-iptv-epg`, `check-stream-health`) and browsed inside Beyond using paginated trigram search (`search_iptv_channels`).
3. **Shared Football Cache in Supabase**: Scheduled `sync-football` and on-demand `get-match-detail` cache fixtures, live scores, standings, lineups, events, stats, and clubs from `worldcup26.ir` (`livescoreFootball`).
4. **Direct Playback & Encrypted Local Vault**: ExoPlayer connects directly to stream URLs (never proxied through Supabase), and personal Xtream/M3U credentials stay hardware-encrypted on-device inside `LiveCredentialVault`.
5. **Unchanged Systems**: Movies, TV Shows, Anime, Stremio add-ons, and local torrent playback remain completely intact on-device.

### Setup
- Add `SUPABASE_URL` and `SUPABASE_ANON_KEY` in AI Studio's **Secrets** panel (mirrored in `.env.example`).
- Apply `/supabase/migrations/202612030001_beyond_hybrid_schema.sql`, set `CRON_SECRET` in Supabase Edge Function secrets, and deploy `/supabase/functions/*`.

