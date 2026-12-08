import { corsHeaders, isAuthorizedWorkerRequest, jsonResponse } from "../_shared/auth.ts";
import { createServiceSupabase } from "../_shared/beyondAuth.ts";
import { dispatchPushToUsers } from "../_shared/beyondBusiness.ts";

function getLocalHour(tz: string): number {
  try {
    const fmt = new Intl.DateTimeFormat("en-US", {
      timeZone: tz || "UTC",
      hour12: false,
      hour: "2-digit",
    });
    const h = Number(fmt.format(new Date()));
    return Number.isFinite(h) ? h % 24 : new Date().getUTCHours();
  } catch {
    return new Date().getUTCHours();
  }
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (!isAuthorizedWorkerRequest(req)) {
    return jsonResponse({ error: "Unauthorized worker invocation" }, 401);
  }

  const supabase = createServiceSupabase();
  let body: any = {};
  try {
    if (req.method === "POST") body = await req.json();
  } catch {
    body = {};
  }

  const nowIso = new Date().toISOString();
  const nowSec = Math.floor(Date.now() / 1000);
  const summary = {
    campaignsDispatched: 0,
    matchRemindersSent: 0,
    morningSchedulesSent: 0,
    lineupAlertsSent: 0,
    highlightsAlertsSent: 0,
    liveAlertsSent: 0,
    mediaAlertsSent: 0,
  };

  try {
    // 0. Load automation switches
    const { data: autoRows } = await supabase
      .from("beyond_notification_automation_config")
      .select("*");
    const autoEnabled = new Map<string, boolean>(
      (autoRows ?? []).map((r: any) => [String(r.category_key), r.is_enabled !== false])
    );

    // 1. Dispatch due scheduled campaigns
    const { data: dueCampaigns } = await supabase
      .from("beyond_notification_campaigns")
      .select("*")
      .eq("status", "SCHEDULED")
      .lte("scheduled_for", nowIso)
      .limit(10);

    for (const camp of dueCampaigns ?? []) {
      const { data: allUsers } = await supabase
        .from("beyond_users")
        .select("user_id")
        .eq("account_status", "ACTIVE");
      let userIds = (allUsers ?? []).map((u: any) => String(u.user_id));

      if ((camp.target_audience === "USER" || camp.target_audience === "SPECIFIC_USER") && camp.target_user_id) {
        userIds = [String(camp.target_user_id)];
      } else if (camp.target_audience === "PREMIUM" || camp.target_audience === "FREE") {
        const { data: actSubs } = await supabase
          .from("beyond_user_subscriptions")
          .select("user_id")
          .in("status", ["ACTIVE", "TRIAL"])
          .gt("expires_at", nowIso);
        const premSet = new Set((actSubs ?? []).map((s: any) => String(s.user_id)));
        userIds = camp.target_audience === "PREMIUM"
          ? userIds.filter((id) => premSet.has(id))
          : userIds.filter((id) => !premSet.has(id));
      }

      const res = await dispatchPushToUsers(supabase, {
        userIds,
        categoryKey: "admin_campaign",
        dedupePrefix: `camp_${camp.id}`,
        title: camp.title,
        body: camp.body,
        deepLinkType: camp.deep_link_type ?? "HOME",
        deepLinkId: camp.deep_link_id ?? undefined,
        bypassPreferences: true,
      });

      await supabase
        .from("beyond_notification_campaigns")
        .update({
          status: "SENT",
          sent_count: res.deliveredTotal,
          failed_count: res.failed,
          sent_at: new Date().toISOString(),
        })
        .eq("id", camp.id);
      summary.campaignsDispatched++;
    }

    // 2. Load followers + notification preferences for automated football & media alerts
    const [{ data: followsRows }, { data: prefsRows }] = await Promise.all([
      supabase.from("beyond_user_follows").select("*"),
      supabase.from("beyond_notification_preferences").select("*").eq("push_enabled", true),
    ]);

    const followsByUser = new Map<string, any[]>();
    for (const f of followsRows ?? []) {
      const arr = followsByUser.get(f.user_id) ?? [];
      arr.push(f);
      followsByUser.set(f.user_id, arr);
    }

    const matchFollowerIds = (fixture: any): string[] => {
      const matched: string[] = [];
      for (const [uid, userFollows] of followsByUser.entries()) {
        const hits = userFollows.some((f: any) => {
          const eid = String(f.entity_id).toLowerCase();
          if (f.follow_type === "MATCH" && eid === String(fixture.id).toLowerCase()) return true;
          if (
            f.follow_type === "COMPETITION" &&
            (eid === String(fixture.competition_category).toLowerCase() ||
              eid === String(fixture.competition_name).toLowerCase())
          ) return true;
          if (
            f.follow_type === "TEAM" &&
            (eid === String(fixture.home_team_id) ||
              eid === String(fixture.away_team_id) ||
              eid === String(fixture.home_team_name).toLowerCase() ||
              eid === String(fixture.away_team_name).toLowerCase())
          ) return true;
          return false;
        });
        if (hits) matched.push(uid);
      }
      return matched;
    };

    // 3. Football Automated Alerts (A: Match Reminders ~45m, B: Morning Schedule, C: Lineups, D: Highlights, E: Live events)
    const todayKey = new Date().toISOString().slice(0, 10);
    const { data: fixtures } = await supabase
      .from("football_fixtures")
      .select("*")
      .gte("kickoff_epoch_seconds", nowSec - 6 * 3600)
      .lte("kickoff_epoch_seconds", nowSec + 24 * 3600)
      .limit(120);

    // 3a. Pre-match Kickoff Reminders
    if (autoEnabled.get("match_reminders") !== false && fixtures) {
      for (const f of fixtures.filter((fx: any) => fx.status === "UPCOMING" && fx.kickoff_epoch_seconds > nowSec)) {
        const followers = matchFollowerIds(f);
        if (followers.length === 0) continue;

        const minsToKickoff = Math.round((Number(f.kickoff_epoch_seconds) - nowSec) / 60);
        for (const uid of followers) {
          const pref = (prefsRows ?? []).find((p: any) => p.user_id === uid);
          const leadMins = Number(pref?.reminder_minutes_before ?? 45);
          if (minsToKickoff <= leadMins && minsToKickoff >= Math.max(0, leadMins - 15)) {
            const res = await dispatchPushToUsers(supabase, {
              userIds: [uid],
              categoryKey: "match_reminders",
              dedupePrefix: `match_rem_${f.id}`,
              title: `Kickoff in ${minsToKickoff} min: ${f.home_team_name} vs ${f.away_team_name}`,
              body: `${f.competition_name} · Starting soon. Tap to open match centre & live streams.`,
              deepLinkType: "MATCH",
              deepLinkId: f.id,
            });
            summary.matchRemindersSent += res.sent;
          }
        }
      }
    }

    // 3b. Morning Schedule Digest in User Local Timezone
    if (autoEnabled.get("morning_schedule") !== false && fixtures) {
      const todayFixtures = fixtures.filter((fx: any) => fx.date_key === todayKey && fx.status === "UPCOMING");
      if (todayFixtures.length > 0) {
        for (const pref of prefsRows ?? []) {
          if (pref.morning_schedule === false) continue;
          const localHour = getLocalHour(pref.timezone || "UTC");
          if (localHour !== Number(pref.morning_hour_local ?? 9)) continue;

          const topLine = todayFixtures
            .slice(0, 3)
            .map((fx: any) => `${fx.home_team_name} vs ${fx.away_team_name}`)
            .join(" · ");
          const res = await dispatchPushToUsers(supabase, {
            userIds: [pref.user_id],
            categoryKey: "morning_schedule",
            dedupePrefix: `morning_${todayKey}`,
            title: `Today's Football Schedule (${todayFixtures.length} matches)`,
            body: topLine,
            deepLinkType: "LIVE_MATCHES",
            deepLinkId: todayKey,
          });
          summary.morningSchedulesSent += res.sent;
        }
      }
    }

    // 3c & 3d & 3e. Lineups, Highlights & Live Match Alerts from synced match details
    const relevantIds = (fixtures ?? []).map((fx: any) => fx.id).slice(0, 30);
    if (relevantIds.length > 0) {
      const { data: detailsRows } = await supabase
        .from("football_match_details")
        .select("*")
        .in("match_id", relevantIds);

      const fixtureMap = new Map<string, any>((fixtures ?? []).map((fx: any) => [fx.id, fx]));
      for (const det of detailsRows ?? []) {
        const fx = fixtureMap.get(det.match_id);
        if (!fx) continue;
        const followers = matchFollowerIds(fx);
        if (followers.length === 0) continue;

        const sum = det.summary_json ?? {};
        const rosters = Array.isArray(sum?.rosters) ? sum.rosters : [];
        const hasLineups = rosters.some((r: any) => Array.isArray(r?.roster) && r.roster.length >= 11);

        if (autoEnabled.get("lineups") !== false && hasLineups && fx.status !== "FINISHED") {
          const res = await dispatchPushToUsers(supabase, {
            userIds: followers,
            categoryKey: "lineups",
            dedupePrefix: `lineups_${fx.id}`,
            title: `Starting Lineups Confirmed: ${fx.home_team_name} vs ${fx.away_team_name}`,
            body: `Verified Starting XI & formations are out for ${fx.competition_name}.`,
            deepLinkType: "MATCH_LINEUPS",
            deepLinkId: fx.id,
          });
          summary.lineupAlertsSent += res.sent;
        }

        if (autoEnabled.get("highlights") !== false && fx.status === "FINISHED") {
          const highlights = Array.isArray(sum?.highlights) ? sum.highlights : [];
          if (highlights.length > 0) {
            const scoreStr = fx.home_score != null && fx.away_score != null
              ? `${fx.home_score}-${fx.away_score}`
              : "FT";
            const res = await dispatchPushToUsers(supabase, {
              userIds: followers,
              categoryKey: "highlights",
              dedupePrefix: `highlights_${fx.id}`,
              title: `Match Highlights: ${fx.home_team_name} ${scoreStr} ${fx.away_team_name}`,
              body: `Official match highlights are ready to watch in Beyond.`,
              deepLinkType: "MATCH_HIGHLIGHTS",
              deepLinkId: fx.id,
            });
            summary.highlightsAlertsSent += res.sent;
          }
        }

        if (autoEnabled.get("live_events") !== false && fx.status === "LIVE") {
          const plays = Array.isArray(det.plays_json?.plays) ? det.plays_json.plays : [];
          const importantGoalOrCard = plays.filter((pl: any) => {
            const t = String(pl?.type?.text ?? pl?.text ?? "").toLowerCase();
            return t.includes("goal") || t.includes("red card");
          }).slice(-1)[0];

          if (importantGoalOrCard) {
            const evtId = String(importantGoalOrCard?.id ?? importantGoalOrCard?.clock?.displayValue ?? "evt");
            const evtText = String(importantGoalOrCard?.text ?? importantGoalOrCard?.type?.text ?? "Match update");
            const res = await dispatchPushToUsers(supabase, {
              userIds: followers,
              categoryKey: "live_events",
              dedupePrefix: `live_${fx.id}_${evtId}`,
              title: `${fx.home_team_name} ${fx.home_score ?? 0}-${fx.away_score ?? 0} ${fx.away_team_name}`,
              body: evtText,
              deepLinkType: "MATCH",
              deepLinkId: fx.id,
            });
            summary.liveAlertsSent += res.sent;
          }
        }
      }
    }

    // 4. Optional New Movies / TV Episodes / Personalized Recommendations triggered via payload
    const mediaReleases = Array.isArray(body?.mediaReleases) ? body.mediaReleases : [];
    for (const mr of mediaReleases) {
      const mediaType = String(mr?.mediaType ?? "MOVIE").toUpperCase();
      const catKey = mediaType === "TV_SHOW" ? "new_tv_shows" : "new_movies";
      if (autoEnabled.get(catKey) === false) continue;

      const { data: users } = await supabase.from("beyond_users").select("user_id").eq("account_status", "ACTIVE");
      const allIds = (users ?? []).map((u: any) => String(u.user_id));
      const res = await dispatchPushToUsers(supabase, {
        userIds: allIds,
        categoryKey: catKey,
        dedupePrefix: `media_rel_${mr.mediaId}`,
        title: mediaType === "TV_SHOW" ? `New Episode: ${mr.title}` : `New Movie Available: ${mr.title}`,
        body: mr.seasonEpisodeLabel
          ? `${mr.seasonEpisodeLabel} is now available to stream on Beyond.`
          : `Now available on Beyond. Tap to open.`,
        deepLinkType: mediaType === "TV_SHOW" ? "TV_SHOW" : "MOVIE",
        deepLinkId: String(mr.mediaId),
      });
      summary.mediaAlertsSent += res.sent;
    }

    return jsonResponse({ ok: true, summary });
  } catch (err) {
    return jsonResponse({ error: String(err) }, 500);
  }
});
