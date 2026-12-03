import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";
import { corsHeaders, jsonResponse } from "../_shared/auth.ts";

const LIVESCORE_BASE = "https://worldcup26.ir";

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });

  const url = new URL(req.url);
  const matchId = (url.searchParams.get("match_id") ?? "").trim();
  const leagueSlug = (url.searchParams.get("league_slug") ?? "").trim();
  const rawEventId = (url.searchParams.get("raw_event_id") ?? matchId.split("_").pop() ?? "").trim();
  const force = url.searchParams.get("force") === "true";

  if (!matchId || !leagueSlug || !rawEventId || !/^[a-z0-9._-]+$/i.test(leagueSlug) || !/^[a-z0-9_-]+$/i.test(rawEventId)) {
    return jsonResponse({ error: "Invalid match_id, league_slug, or raw_event_id" }, 400);
  }

  const supabase = createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
    { auth: { persistSession: false } }
  );

  try {
    const { data: existing } = await supabase
      .from("football_match_details")
      .select("match_id, league_slug, raw_event_id, match_status, summary_json, plays_json, last_synced_at")
      .eq("match_id", matchId)
      .maybeSingle();

    if (existing && !force) {
      const ageMs = Date.now() - Date.parse(existing.last_synced_at);
      const ttlMs = existing.match_status === "LIVE"
        ? 45_000
        : existing.match_status === "FINISHED"
        ? 12 * 3600_000
        : 10 * 60_000;
      if (ageMs < ttlMs) {
        return jsonResponse({ cached: true, detail: existing });
      }
    }

    const [sumResp, playsResp] = await Promise.all([
      fetch(`${LIVESCORE_BASE}/get/soccer/${encodeURIComponent(leagueSlug)}/matches/${encodeURIComponent(rawEventId)}/summary`),
      fetch(`${LIVESCORE_BASE}/get/soccer/${encodeURIComponent(leagueSlug)}/matches/${encodeURIComponent(rawEventId)}/plays?important=true&limit=300`),
    ]);

    if (!sumResp.ok) {
      if (existing) return jsonResponse({ cached: true, stale: true, detail: existing });
      return jsonResponse({ error: `Upstream HTTP ${sumResp.status}` }, 502);
    }

    const summaryJson = await sumResp.json();
    const playsJson = playsResp.ok ? await playsResp.json() : { plays: [] };
    const status = String(summaryJson?.header?.competitions?.[0]?.status?.type?.state ?? "pre").toLowerCase();
    const matchStatus = status === "in" ? "LIVE" : status === "post" ? "FINISHED" : "UPCOMING";

    const upserted = {
      match_id: matchId,
      league_slug: leagueSlug,
      raw_event_id: rawEventId,
      match_status: matchStatus,
      summary_json: summaryJson,
      plays_json: playsJson,
      last_synced_at: new Date().toISOString(),
    };

    await supabase.from("football_match_details").upsert(upserted, { onConflict: "match_id" });
    return jsonResponse({ cached: false, detail: upserted });
  } catch (err) {
    return jsonResponse({ error: String(err) }, 500);
  }
});
