import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";
import { corsHeaders, isAuthorizedWorkerRequest, jsonResponse } from "../_shared/auth.ts";

const LIVESCORE_BASE = "https://worldcup26.ir";
const PRIORITIZED_SLUGS = [
  "eng.1",
  "esp.1",
  "ksa.1",
  "ger.1",
  "ita.1",
  "fra.1",
  "eng.fa",
  "esp.copa_del_rey",
  "ned.1",
  "por.1",
];

function mapCompetitionCategory(slug: string, name: string, country: string): string {
  const s = slug.toLowerCase();
  if (s === "esp.1") return "LA_LIGA";
  if (s === "eng.1") return "PREMIER_LEAGUE";
  if (s === "uefa.champions") return "CHAMPIONS_LEAGUE";
  if (s === "ksa.1") return "SAUDI_PRO_LEAGUE";
  if (s === "ita.1") return "SERIE_A";
  if (s === "ger.1") return "BUNDESLIGA";
  if (s === "fra.1") return "LIGUE_1";
  if (s === "uefa.europa") return "EUROPA_LEAGUE";
  const ln = name.toLowerCase();
  const lc = country.toLowerCase();
  if (lc.includes("saudi") || ln.includes("saudi pro") || ln.includes("roshn")) return "SAUDI_PRO_LEAGUE";
  if (lc.includes("england") && ln.includes("premier")) return "PREMIER_LEAGUE";
  if (lc.includes("spain") && ln.includes("la liga")) return "LA_LIGA";
  if (ln.includes("champions league")) return "CHAMPIONS_LEAGUE";
  return "OTHER";
}

function formatYyyymmdd(offsetDays: number): string {
  const dt = new Date(Date.now() + offsetDays * 86_400_000);
  const y = dt.getUTCFullYear();
  const m = String(dt.getUTCMonth() + 1).padStart(2, "0");
  const d = String(dt.getUTCDate()).padStart(2, "0");
  return `${y}${m}${d}`;
}

function parseFixtureEvent(ev: any, slug: string, leagueMeta: { name: string; logoUrl: string | null; country: string }) {
  const eventId = String(ev?.id ?? "");
  if (!eventId) return null;
  const dateStr = String(ev?.date ?? "");
  const epochMs = Date.parse(dateStr);
  const kickoffEpochSeconds = Number.isNaN(epochMs) ? 0 : Math.floor(epochMs / 1000);
  const dateKey = dateStr.length >= 10 ? dateStr.slice(0, 10) : new Date().toISOString().slice(0, 10);

  const comp = Array.isArray(ev?.competitions) ? ev.competitions[0] : ev;
  const competitors = Array.isArray(ev?.competitors)
    ? ev.competitors
    : Array.isArray(comp?.competitors)
    ? comp.competitors
    : [];
  const home = competitors.find((c: any) => c?.homeAway === "home") ?? competitors[0];
  const away = competitors.find((c: any) => c?.homeAway === "away") ?? competitors[1];
  const homeName = home?.team?.displayName || home?.team?.shortDisplayName || home?.team?.name || "Home";
  const awayName = away?.team?.displayName || away?.team?.shortDisplayName || away?.team?.name || "Away";

  const statusObj = ev?.status ?? comp?.status ?? {};
  const state = String(statusObj?.type?.state ?? statusObj?.state ?? "pre").toLowerCase();
  const completed = Boolean(statusObj?.type?.completed ?? statusObj?.completed ?? false);
  const statusShort = String(statusObj?.type?.shortDetail ?? statusObj?.shortDetail ?? "");
  const status = state === "in"
    ? "LIVE"
    : completed || state === "post"
    ? "FINISHED"
    : statusShort.toLowerCase().includes("postp")
    ? "POSTPONED"
    : "UPCOMING";

  const clock = typeof statusObj?.clock === "number" ? Math.round(statusObj.clock / 60) : null;
  const parseScore = (v: unknown): number | null => {
    if (v === null || v === undefined || v === "") return null;
    const n = Number(v);
    return Number.isFinite(n) ? n : null;
  };
  const cat = mapCompetitionCategory(slug, leagueMeta.name, leagueMeta.country);
  const combinedTeams = `${homeName} ${awayName}`.toLowerCase();

  return {
    id: `lsf_${slug}_${eventId}`,
    raw_event_id: eventId,
    league_slug: slug,
    date_key: dateKey,
    competition_id: Number(ev?.league?.id ?? 0) || 0,
    competition_name: leagueMeta.name,
    competition_logo_url: leagueMeta.logoUrl,
    competition_country: leagueMeta.country,
    competition_category: cat,
    home_team_id: Number(home?.team?.id ?? 0) || 0,
    home_team_name: homeName,
    home_team_logo_url: home?.team?.logo ?? home?.team?.logos?.[0]?.href ?? null,
    away_team_id: Number(away?.team?.id ?? 0) || 0,
    away_team_name: awayName,
    away_team_logo_url: away?.team?.logo ?? away?.team?.logos?.[0]?.href ?? null,
    kickoff_epoch_seconds: kickoffEpochSeconds,
    status,
    status_short: statusShort || (status === "FINISHED" ? "FT" : status),
    elapsed_minutes: clock && clock > 0 ? clock : null,
    home_score: parseScore(home?.score),
    away_score: parseScore(away?.score),
    venue_name: comp?.venue?.fullName ?? ev?.venue?.fullName ?? null,
    involves_saudi_club:
      cat === "SAUDI_PRO_LEAGUE" ||
      /al nassr|al-nassr|al hilal|al-hilal|al ittihad|al-ittihad|al ahli|al-ahli|al shabab/.test(combinedTeams),
    last_synced_at: new Date().toISOString(),
  };
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (!isAuthorizedWorkerRequest(req)) {
    return jsonResponse({ error: "Unauthorized worker invocation" }, 401);
  }

  const supabase = createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
    { auth: { persistSession: false } }
  );

  let mode = "full";
  try {
    const body = await req.json();
    if (typeof body?.mode === "string") mode = body.mode;
  } catch {
    // default full
  }

  try {
    // 1. Meta & active leagues
    const [metaResp, leaguesResp] = await Promise.all([
      fetch(`${LIVESCORE_BASE}/get/soccer/meta`),
      fetch(`${LIVESCORE_BASE}/get/soccer/leagues?kind=club&available=true`),
    ]);

    if (metaResp.ok) {
      const metaJson = await metaResp.json();
      await supabase.from("football_sync_meta").upsert({
        id: "soccer",
        source_name: metaJson?.service?.name ?? "livescoreFootball (worldcup26.ir)",
        source_repo_url: "https://github.com/rezarahiminia/livescoreFootball",
        last_successful_sync_at: metaJson?.sync?.lastSuccessfulSyncAt ?? metaJson?.lastSyncedAt ?? new Date().toISOString(),
        generated_at: metaJson?.generatedAt ?? new Date().toISOString(),
        competitions_count: Number(metaJson?.coverage?.competitions ?? 0) || 0,
        active_club_competitions: Number(metaJson?.coverage?.activeClubCompetitions ?? 0) || 0,
        active_international_competitions: Number(metaJson?.coverage?.activeInternationalCompetitions ?? 0) || 0,
        matches_count: Number(metaJson?.coverage?.matches ?? 0) || 0,
        raw_meta_json: metaJson,
        updated_at: new Date().toISOString(),
      }, { onConflict: "id" });
    }

    const leaguesMap = new Map<string, { name: string; logoUrl: string | null; country: string }>();
    if (leaguesResp.ok) {
      const leaguesJson = await leaguesResp.json();
      const rawLeagues = Array.isArray(leaguesJson?.leagues) ? leaguesJson.leagues : [];
      const leagueRows = rawLeagues.map((l: any) => {
        const slug = String(l.slug ?? "");
        const name = String(l.name ?? slug);
        const country = String(l.country ?? "");
        const logoUrl = l.logoUrl ?? l.logo ?? l.logos?.[0]?.href ?? null;
        if (slug) leaguesMap.set(slug, { name, logoUrl, country });
        return {
          slug,
          league_id: String(l.id ?? ""),
          name,
          abbreviation: String(l.abbreviation ?? name),
          country,
          kind: String(l.kind ?? "club"),
          logo_url: logoUrl,
          season_year: typeof l.seasonYear === "number" ? l.seasonYear : null,
          active: l.active !== false,
          competition_category: mapCompetitionCategory(slug, name, country),
          last_synced_at: l.lastSyncedAt ?? new Date().toISOString(),
          updated_at: new Date().toISOString(),
        };
      }).filter((r: any) => r.slug);

      if (leagueRows.length > 0) {
        await supabase.from("football_leagues").upsert(leagueRows, { onConflict: "slug" });
      }
    }

    const activeSlugs = PRIORITIZED_SLUGS.filter((s) => leaguesMap.size === 0 || leaguesMap.has(s));
    const slugsToSync = activeSlugs.length > 0 ? activeSlugs : PRIORITIZED_SLUGS.slice(0, 6);

    const fromDate = mode === "live" ? formatYyyymmdd(-1) : formatYyyymmdd(-2);
    const toDate = mode === "live" ? formatYyyymmdd(1) : formatYyyymmdd(30);

    const fixtureRows: any[] = [];
    let syncedStandings = 0;

    for (const slug of slugsToSync) {
      const meta = leaguesMap.get(slug) ?? { name: slug, logoUrl: null, country: "" };
      const url = mode === "live"
        ? `${LIVESCORE_BASE}/get/soccer/${slug}/fixtures?status=live&limit=50`
        : `${LIVESCORE_BASE}/get/soccer/${slug}/fixtures?from=${fromDate}&to=${toDate}&limit=150`;
      const fResp = await fetch(url);
      if (fResp.ok) {
        const fJson = await fResp.json();
        const events = Array.isArray(fJson?.events) ? fJson.events : Array.isArray(fJson?.matches) ? fJson.matches : [];
        for (const ev of events) {
          const parsed = parseFixtureEvent(ev, slug, meta);
          if (parsed) fixtureRows.push(parsed);
        }
      }

      if (mode !== "live") {
        const stResp = await fetch(`${LIVESCORE_BASE}/get/soccer/${slug}/standings`);
        if (stResp.ok) {
          const stJson = await stResp.json();
          await supabase.from("football_standings").upsert({
            league_slug: slug,
            league_name: meta.name,
            season_display_name: stJson?.season?.displayName ?? null,
            rows_json: stJson,
            raw_json: stJson,
            last_synced_at: new Date().toISOString(),
          }, { onConflict: "league_slug" });
          syncedStandings++;
        }
      }
    }

    if (fixtureRows.length > 0) {
      for (let i = 0; i < fixtureRows.length; i += 250) {
        await supabase.from("football_fixtures").upsert(fixtureRows.slice(i, i + 250), { onConflict: "id" });
      }
    }

    // Refresh match details for active live fixtures (top 6) so clients hit shared Supabase cache
    const liveMatches = fixtureRows.filter((f) => f.status === "LIVE").slice(0, 6);
    for (const liveMatch of liveMatches) {
      const [sumResp, playsResp] = await Promise.all([
        fetch(`${LIVESCORE_BASE}/get/soccer/${liveMatch.league_slug}/matches/${liveMatch.raw_event_id}/summary`),
        fetch(`${LIVESCORE_BASE}/get/soccer/${liveMatch.league_slug}/matches/${liveMatch.raw_event_id}/plays?important=true&limit=300`),
      ]);
      if (sumResp.ok) {
        const sumJson = await sumResp.json();
        const playsJson = playsResp.ok ? await playsResp.json() : { plays: [] };
        await supabase.from("football_match_details").upsert({
          match_id: liveMatch.id,
          league_slug: liveMatch.league_slug,
          raw_event_id: liveMatch.raw_event_id,
          match_status: liveMatch.status,
          summary_json: sumJson,
          plays_json: playsJson,
          last_synced_at: new Date().toISOString(),
        }, { onConflict: "match_id" });
      }
    }

    return jsonResponse({
      status: "ok",
      mode,
      fixturesSynced: fixtureRows.length,
      standingsSynced: syncedStandings,
      liveMatchDetailsRefreshed: liveMatches.length,
    });
  } catch (err) {
    return jsonResponse({ error: String(err) }, 500);
  }
});
