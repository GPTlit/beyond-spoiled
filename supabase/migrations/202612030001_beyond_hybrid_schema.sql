-- Beyond Hybrid Backend Schema: Public IPTV Directory, Pre-Processed EPG, Stream Health & Football Cache
-- Zero-trust Row-Level Security: Public read (SELECT) via anon/authenticated; writes restricted strictly to service_role Edge Functions.

CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- Optional scheduling extensions (enabled if supported by the Supabase project)
DO $$
BEGIN
    CREATE EXTENSION IF NOT EXISTS pg_cron;
    CREATE EXTENSION IF NOT EXISTS pg_net;
EXCEPTION
    WHEN OTHERS THEN
        RAISE NOTICE 'pg_cron / pg_net extension setup skipped: %', SQLERRM;
END $$;

-- =====================================================================
-- 1. PUBLIC IPTV CHANNELS & PRE-JOINED NOW/NEXT EPG
-- =====================================================================
CREATE TABLE IF NOT EXISTS public.public_iptv_channels (
    id TEXT PRIMARY KEY,
    canonical_key TEXT NOT NULL,
    name TEXT NOT NULL,
    original_name TEXT,
    logo_url TEXT,
    stream_url TEXT NOT NULL UNIQUE,
    category TEXT NOT NULL DEFAULT 'Entertainment',
    country_code TEXT,
    country_name TEXT,
    country_region TEXT NOT NULL DEFAULT 'International TV',
    language_code TEXT,
    language_name TEXT,
    stream_format TEXT NOT NULL DEFAULT 'HLS',
    source_repo TEXT NOT NULL DEFAULT 'iptv-org/iptv',
    verified_competitions TEXT,
    playback_status TEXT NOT NULL DEFAULT 'UNVERIFIED',
    last_health_check_at TIMESTAMPTZ,
    latency_ms BIGINT NOT NULL DEFAULT 0,
    consecutive_failures INT NOT NULL DEFAULT 0,
    next_health_retry_at TIMESTAMPTZ,
    is_arabic BOOLEAN NOT NULL DEFAULT FALSE,
    tvg_id TEXT,
    is_sports BOOLEAN NOT NULL DEFAULT FALSE,
    is_football BOOLEAN NOT NULL DEFAULT FALSE,
    is_priority BOOLEAN NOT NULL DEFAULT FALSE,
    priority_tier TEXT,
    priority_rank INT NOT NULL DEFAULT 1000,
    user_agent TEXT,
    referer TEXT,
    headers_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    now_playing_title TEXT,
    now_playing_description TEXT,
    now_playing_start_at TIMESTAMPTZ,
    now_playing_end_at TIMESTAMPTZ,
    next_up_title TEXT,
    next_up_start_at TIMESTAMPTZ,
    epg_updated_at TIMESTAMPTZ,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_iptv_active_priority
    ON public.public_iptv_channels (is_active, is_priority, priority_rank, name);

CREATE INDEX IF NOT EXISTS idx_iptv_filters
    ON public.public_iptv_channels (category, country_region, language_name);

CREATE INDEX IF NOT EXISTS idx_iptv_health_queue
    ON public.public_iptv_channels (playback_status, next_health_retry_at)
    WHERE is_active = TRUE;

CREATE INDEX IF NOT EXISTS idx_iptv_search_trgm
    ON public.public_iptv_channels
    USING GIN (
        (
            name || ' ' ||
            COALESCE(original_name, '') || ' ' ||
            category || ' ' ||
            COALESCE(country_name, '') || ' ' ||
            COALESCE(verified_competitions, '') || ' ' ||
            COALESCE(tvg_id, '')
        ) gin_trgm_ops
    );

-- =====================================================================
-- 2. EPG PROGRAMMES (AGGREGATED OFF-DEVICE BY EDGE FUNCTION)
-- =====================================================================
CREATE TABLE IF NOT EXISTS public.epg_programmes (
    id TEXT PRIMARY KEY,
    channel_epg_id TEXT NOT NULL,
    channel_display_name TEXT,
    canonical_key TEXT,
    title TEXT NOT NULL,
    description TEXT,
    category TEXT,
    start_at TIMESTAMPTZ NOT NULL,
    end_at TIMESTAMPTZ NOT NULL,
    is_football_match BOOLEAN NOT NULL DEFAULT FALSE,
    icon_url TEXT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_epg_canonical_end
    ON public.epg_programmes (canonical_key, end_at);

CREATE INDEX IF NOT EXISTS idx_epg_channel_start
    ON public.epg_programmes (channel_epg_id, start_at);

-- =====================================================================
-- 3. SHARED FOOTBALL DATA CACHE (SYNCED BY SUPABASE CRON WORKER)
-- =====================================================================
CREATE TABLE IF NOT EXISTS public.football_sync_meta (
    id TEXT PRIMARY KEY DEFAULT 'soccer',
    source_name TEXT NOT NULL DEFAULT 'livescoreFootball (worldcup26.ir)',
    source_repo_url TEXT NOT NULL DEFAULT 'https://github.com/rezarahiminia/livescoreFootball',
    last_successful_sync_at TIMESTAMPTZ,
    generated_at TIMESTAMPTZ,
    competitions_count INT NOT NULL DEFAULT 0,
    active_club_competitions INT NOT NULL DEFAULT 0,
    active_international_competitions INT NOT NULL DEFAULT 0,
    matches_count INT NOT NULL DEFAULT 0,
    raw_meta_json JSONB,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.football_leagues (
    slug TEXT PRIMARY KEY,
    league_id TEXT NOT NULL,
    name TEXT NOT NULL,
    abbreviation TEXT,
    country TEXT NOT NULL DEFAULT '',
    kind TEXT NOT NULL DEFAULT 'club',
    logo_url TEXT,
    season_year INT,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    competition_category TEXT NOT NULL DEFAULT 'OTHER',
    last_synced_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.football_fixtures (
    id TEXT PRIMARY KEY,
    raw_event_id TEXT NOT NULL,
    league_slug TEXT NOT NULL,
    date_key TEXT NOT NULL,
    competition_id INT NOT NULL DEFAULT 0,
    competition_name TEXT NOT NULL,
    competition_logo_url TEXT,
    competition_country TEXT NOT NULL DEFAULT '',
    competition_category TEXT NOT NULL,
    home_team_id INT NOT NULL DEFAULT 0,
    home_team_name TEXT NOT NULL,
    home_team_logo_url TEXT,
    away_team_id INT NOT NULL DEFAULT 0,
    away_team_name TEXT NOT NULL,
    away_team_logo_url TEXT,
    kickoff_epoch_seconds BIGINT NOT NULL,
    status TEXT NOT NULL,
    status_short TEXT NOT NULL,
    elapsed_minutes INT,
    home_score INT,
    away_score INT,
    venue_name TEXT,
    involves_saudi_club BOOLEAN NOT NULL DEFAULT FALSE,
    last_synced_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_football_fixtures_date_status
    ON public.football_fixtures (date_key, status, kickoff_epoch_seconds);

CREATE INDEX IF NOT EXISTS idx_football_fixtures_status
    ON public.football_fixtures (status, kickoff_epoch_seconds);

CREATE TABLE IF NOT EXISTS public.football_standings (
    league_slug TEXT PRIMARY KEY,
    league_name TEXT,
    season_display_name TEXT,
    rows_json JSONB NOT NULL DEFAULT '[]'::jsonb,
    raw_json JSONB,
    last_synced_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.football_match_details (
    match_id TEXT PRIMARY KEY,
    league_slug TEXT NOT NULL,
    raw_event_id TEXT NOT NULL,
    match_status TEXT NOT NULL DEFAULT 'UPCOMING',
    summary_json JSONB NOT NULL,
    plays_json JSONB NOT NULL DEFAULT '[]'::jsonb,
    last_synced_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.football_clubs (
    club_key TEXT PRIMARY KEY,
    league_slug TEXT NOT NULL,
    team_id INT NOT NULL,
    team_name TEXT NOT NULL,
    short_name TEXT,
    logo_url TEXT,
    club_detail_json JSONB NOT NULL,
    last_synced_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_football_clubs_league_team
    ON public.football_clubs (league_slug, team_id);

-- =====================================================================
-- 4. ROW-LEVEL SECURITY (PUBLIC READ-ONLY FOR CLIENTS, WRITES VIA SERVICE ROLE ONLY)
-- =====================================================================
ALTER TABLE public.public_iptv_channels ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.epg_programmes ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.football_sync_meta ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.football_leagues ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.football_fixtures ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.football_standings ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.football_match_details ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.football_clubs ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "Public read public_iptv_channels" ON public.public_iptv_channels;
CREATE POLICY "Public read public_iptv_channels"
    ON public.public_iptv_channels FOR SELECT
    TO anon, authenticated
    USING (is_active = TRUE);

DROP POLICY IF EXISTS "Public read epg_programmes" ON public.epg_programmes;
CREATE POLICY "Public read epg_programmes"
    ON public.epg_programmes FOR SELECT
    TO anon, authenticated
    USING (TRUE);

DROP POLICY IF EXISTS "Public read football_sync_meta" ON public.football_sync_meta;
CREATE POLICY "Public read football_sync_meta"
    ON public.football_sync_meta FOR SELECT
    TO anon, authenticated
    USING (TRUE);

DROP POLICY IF EXISTS "Public read football_leagues" ON public.football_leagues;
CREATE POLICY "Public read football_leagues"
    ON public.football_leagues FOR SELECT
    TO anon, authenticated
    USING (TRUE);

DROP POLICY IF EXISTS "Public read football_fixtures" ON public.football_fixtures;
CREATE POLICY "Public read football_fixtures"
    ON public.football_fixtures FOR SELECT
    TO anon, authenticated
    USING (TRUE);

DROP POLICY IF EXISTS "Public read football_standings" ON public.football_standings;
CREATE POLICY "Public read football_standings"
    ON public.football_standings FOR SELECT
    TO anon, authenticated
    USING (TRUE);

DROP POLICY IF EXISTS "Public read football_match_details" ON public.football_match_details;
CREATE POLICY "Public read football_match_details"
    ON public.football_match_details FOR SELECT
    TO anon, authenticated
    USING (TRUE);

DROP POLICY IF EXISTS "Public read football_clubs" ON public.football_clubs;
CREATE POLICY "Public read football_clubs"
    ON public.football_clubs FOR SELECT
    TO anon, authenticated
    USING (TRUE);

-- =====================================================================
-- 5. PARAMETERIZED PAGINATED SEARCH & DIRECTORY STATS RPCs
-- =====================================================================
CREATE OR REPLACE FUNCTION public.search_iptv_channels(
    p_query TEXT DEFAULT '',
    p_category TEXT DEFAULT 'All',
    p_region TEXT DEFAULT 'All Regions',
    p_language TEXT DEFAULT 'All Languages',
    p_only_priority BOOLEAN DEFAULT FALSE,
    p_exclude_priority BOOLEAN DEFAULT FALSE,
    p_limit INT DEFAULT 40,
    p_offset INT DEFAULT 0
)
RETURNS TABLE (
    id TEXT,
    canonical_key TEXT,
    name TEXT,
    original_name TEXT,
    logo_url TEXT,
    stream_url TEXT,
    category TEXT,
    country_code TEXT,
    country_name TEXT,
    country_region TEXT,
    language_code TEXT,
    language_name TEXT,
    stream_format TEXT,
    source_repo TEXT,
    verified_competitions TEXT,
    playback_status TEXT,
    last_health_check_epoch_ms BIGINT,
    latency_ms BIGINT,
    is_arabic BOOLEAN,
    tvg_id TEXT,
    is_sports BOOLEAN,
    is_football BOOLEAN,
    is_priority BOOLEAN,
    priority_tier TEXT,
    priority_rank INT,
    user_agent TEXT,
    referer TEXT,
    headers_json JSONB,
    now_playing_title TEXT,
    now_playing_start_epoch_ms BIGINT,
    now_playing_end_epoch_ms BIGINT,
    next_up_title TEXT,
    next_up_start_epoch_ms BIGINT,
    total_matches BIGINT
)
LANGUAGE SQL
STABLE
SECURITY INVOKER
AS $$
    WITH params AS (
        SELECT
            TRIM(COALESCE(p_query, '')) AS q,
            TRIM(COALESCE(p_category, 'All')) AS cat,
            TRIM(COALESCE(p_region, 'All Regions')) AS reg,
            TRIM(COALESCE(p_language, 'All Languages')) AS lang,
            LEAST(GREATEST(COALESCE(p_limit, 40), 1), 250) AS safe_limit,
            GREATEST(COALESCE(p_offset, 0), 0) AS safe_offset
    ),
    filtered AS (
        SELECT c.*
        FROM public.public_iptv_channels c, params p
        WHERE c.is_active = TRUE
          AND c.playback_status <> 'UNSUPPORTED'
          AND (NOT p_only_priority OR c.is_priority = TRUE)
          AND (NOT p_exclude_priority OR c.is_priority = FALSE)
          AND (
              p.cat = '' OR LOWER(p.cat) = 'all'
              OR (LOWER(p.cat) = 'arabic sports' AND c.is_arabic = TRUE AND (c.is_sports = TRUE OR c.is_football = TRUE))
              OR (LOWER(p.cat) = 'international sports' AND c.is_arabic = FALSE AND (c.is_sports = TRUE OR c.is_football = TRUE))
              OR (LOWER(p.cat) = 'working' AND c.playback_status = 'WORKING')
              OR (LOWER(p.cat) = 'unavailable' AND c.playback_status = 'UNAVAILABLE')
              OR (LOWER(p.cat) = 'football' AND c.is_football = TRUE)
              OR (LOWER(p.cat) = 'sports' AND (c.is_sports = TRUE OR c.is_football = TRUE))
              OR LOWER(c.category) = LOWER(p.cat)
          )
          AND (
              p.reg = '' OR LOWER(p.reg) = 'all regions'
              OR LOWER(c.country_region) = LOWER(p.reg)
              OR LOWER(COALESCE(c.country_name, '')) = LOWER(p.reg)
          )
          AND (
              p.lang = '' OR LOWER(p.lang) = 'all languages'
              OR (LOWER(p.lang) = 'arabic' AND (c.is_arabic = TRUE OR LOWER(COALESCE(c.language_code, '')) = 'ara'))
              OR LOWER(COALESCE(c.language_name, '')) = LOWER(p.lang)
              OR LOWER(COALESCE(c.language_code, '')) = LOWER(p.lang)
          )
          AND (
              p.q = ''
              OR c.name ILIKE '%' || p.q || '%'
              OR COALESCE(c.original_name, '') ILIKE '%' || p.q || '%'
              OR c.category ILIKE '%' || p.q || '%'
              OR COALESCE(c.country_name, '') ILIKE '%' || p.q || '%'
              OR COALESCE(c.verified_competitions, '') ILIKE '%' || p.q || '%'
              OR COALESCE(c.tvg_id, '') ILIKE '%' || p.q || '%'
          )
    )
    SELECT
        f.id,
        f.canonical_key,
        f.name,
        f.original_name,
        f.logo_url,
        f.stream_url,
        f.category,
        f.country_code,
        f.country_name,
        f.country_region,
        f.language_code,
        f.language_name,
        f.stream_format,
        f.source_repo,
        f.verified_competitions,
        f.playback_status,
        COALESCE((EXTRACT(EPOCH FROM f.last_health_check_at) * 1000)::BIGINT, 0) AS last_health_check_epoch_ms,
        f.latency_ms,
        f.is_arabic,
        f.tvg_id,
        f.is_sports,
        f.is_football,
        f.is_priority,
        f.priority_tier,
        f.priority_rank,
        f.user_agent,
        f.referer,
        f.headers_json,
        f.now_playing_title,
        (EXTRACT(EPOCH FROM f.now_playing_start_at) * 1000)::BIGINT AS now_playing_start_epoch_ms,
        (EXTRACT(EPOCH FROM f.now_playing_end_at) * 1000)::BIGINT AS now_playing_end_epoch_ms,
        f.next_up_title,
        (EXTRACT(EPOCH FROM f.next_up_start_at) * 1000)::BIGINT AS next_up_start_epoch_ms,
        COUNT(*) OVER() AS total_matches
    FROM filtered f, params p
    ORDER BY
        CASE WHEN p.q <> '' AND LOWER(f.name) = LOWER(p.q) THEN 0
             WHEN p.q <> '' AND LOWER(f.name) LIKE LOWER(p.q) || '%' THEN 1
             ELSE 2 END ASC,
        f.is_priority DESC,
        f.priority_rank ASC,
        CASE f.playback_status
            WHEN 'WORKING' THEN 0
            WHEN 'UNVERIFIED' THEN 1
            WHEN 'UNSTABLE' THEN 2
            ELSE 3
        END ASC,
        (f.logo_url IS NULL OR f.logo_url = '') ASC,
        f.name ASC
    LIMIT (SELECT safe_limit FROM params)
    OFFSET (SELECT safe_offset FROM params);
$$;

CREATE OR REPLACE FUNCTION public.get_iptv_directory_stats()
RETURNS TABLE (
    total_active BIGINT,
    priority_count BIGINT,
    remote_overflow_count BIGINT,
    working_count BIGINT,
    last_updated_at TIMESTAMPTZ
)
LANGUAGE SQL
STABLE
SECURITY INVOKER
AS $$
    SELECT
        COUNT(*) FILTER (WHERE is_active = TRUE AND playback_status <> 'UNSUPPORTED') AS total_active,
        COUNT(*) FILTER (WHERE is_active = TRUE AND is_priority = TRUE AND playback_status <> 'UNSUPPORTED') AS priority_count,
        COUNT(*) FILTER (WHERE is_active = TRUE AND is_priority = FALSE AND playback_status <> 'UNSUPPORTED') AS remote_overflow_count,
        COUNT(*) FILTER (WHERE is_active = TRUE AND playback_status = 'WORKING') AS working_count,
        MAX(updated_at) AS last_updated_at
    FROM public.public_iptv_channels;
$$;

GRANT EXECUTE ON FUNCTION public.search_iptv_channels(TEXT, TEXT, TEXT, TEXT, BOOLEAN, BOOLEAN, INT, INT) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.get_iptv_directory_stats() TO anon, authenticated;

-- =====================================================================
-- 6. RECOMMENDED PG_CRON SCHEDULE (CONFIGURE PROJECT URL + CRON SECRET IN VAULT)
-- =====================================================================
-- After setting Supabase Vault secrets `beyond_project_url` and `beyond_cron_secret`:
-- SELECT cron.schedule(
--   'beyond-sync-football-live',
--   '*/2 * * * *',
--   $$ SELECT net.http_post(
--        url := (SELECT decrypted_secret FROM vault.decrypted_secrets WHERE name = 'beyond_project_url') || '/functions/v1/sync-football',
--        headers := jsonb_build_object('Content-Type', 'application/json', 'x-cron-secret', (SELECT decrypted_secret FROM vault.decrypted_secrets WHERE name = 'beyond_cron_secret')),
--        body := '{"mode":"live"}'::jsonb
--      ); $$
-- );
-- SELECT cron.schedule(
--   'beyond-sync-iptv-epg',
--   '0 */4 * * *',
--   $$ SELECT net.http_post(
--        url := (SELECT decrypted_secret FROM vault.decrypted_secrets WHERE name = 'beyond_project_url') || '/functions/v1/sync-iptv-epg',
--        headers := jsonb_build_object('Content-Type', 'application/json', 'x-cron-secret', (SELECT decrypted_secret FROM vault.decrypted_secrets WHERE name = 'beyond_cron_secret')),
--        body := '{}'::jsonb
--      ); $$
-- );
-- SELECT cron.schedule(
--   'beyond-check-stream-health',
--   '*/10 * * * *',
--   $$ SELECT net.http_post(
--        url := (SELECT decrypted_secret FROM vault.decrypted_secrets WHERE name = 'beyond_project_url') || '/functions/v1/check-stream-health',
--        headers := jsonb_build_object('Content-Type', 'application/json', 'x-cron-secret', (SELECT decrypted_secret FROM vault.decrypted_secrets WHERE name = 'beyond_cron_secret')),
--        body := '{"batchSize":45}'::jsonb
--      ); $$
-- );
