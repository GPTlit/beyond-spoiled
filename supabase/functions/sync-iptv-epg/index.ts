import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";
import { corsHeaders, isAuthorizedWorkerRequest, jsonResponse } from "../_shared/auth.ts";
import {
  classifyChannel,
  isSafePublicHttpUrl,
  normalizeCanonicalKey,
  parseM3uText,
  stableChannelId,
} from "../_shared/broadcaster_priority.ts";

interface IptvOrgChannelMeta {
  id: string;
  name: string;
  categories?: string[];
  country?: string;
  is_nsfw?: boolean;
}

interface IptvOrgLogo {
  channel: string;
  url: string;
  feed?: string | null;
}

interface IptvOrgStream {
  channel?: string | null;
  title?: string | null;
  url: string;
  user_agent?: string | null;
  referrer?: string | null;
}

interface EpgProgrammeRow {
  id: string;
  channel_epg_id: string;
  channel_display_name: string;
  canonical_key: string;
  title: string;
  description: string | null;
  category: string | null;
  start_at: string;
  end_at: string;
  is_football_match: boolean;
}

const CURATED_M3U_SOURCES = [
  { repo: "iptv-org/iptv", url: "https://iptv-org.github.io/iptv/categories/sports.m3u" },
  { repo: "iptv-org/iptv", url: "https://iptv-org.github.io/iptv/languages/ara.m3u" },
  { repo: "iptv-org/iptv", url: "https://iptv-org.github.io/iptv/countries/za.m3u" },
  { repo: "Free-TV/IPTV", url: "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8" },
  { repo: "freecasthub/public-iptv", url: "https://raw.githubusercontent.com/freecasthub/public-iptv/main/playlists/sports.m3u" },
  { repo: "freecasthub/public-iptv", url: "https://raw.githubusercontent.com/freecasthub/public-iptv/main/playlists/news.m3u" },
];

const EPG_XML_SOURCES = [
  "https://al7omed.github.io/bein-epg/guide.xml",
  "https://raw.githubusercontent.com/al7omed/bein-epg/main/guide.xml",
];

function parseXmltvDate(raw: string): Date | null {
  const cleaned = raw.trim();
  const match = cleaned.match(/^(\d{4})(\d{2})(\d{2})(\d{2})(\d{2})(\d{2})\s*([+-]\d{4})?/);
  if (!match) return null;
  const [, y, m, d, hh, mm, ss, tz] = match;
  const isoTz = tz ? `${tz.slice(0, 3)}:${tz.slice(3, 5)}` : "Z";
  const dt = new Date(`${y}-${m}-${d}T${hh}:${mm}:${ss}${isoTz}`);
  return Number.isNaN(dt.getTime()) ? null : dt;
}

function unescapeXml(s: string): string {
  return s
    .replace(/&amp;/g, "&")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'");
}

function parseLightweightXmltv(xmlText: string): EpgProgrammeRow[] {
  const now = Date.now();
  const minEnd = now - 2 * 3600_000;
  const maxStart = now + 48 * 3600_000;
  const channelNames = new Map<string, string>();
  const chRegex = /<channel\s+[^>]*id="([^"]+)"[^>]*>([\s\S]*?)<\/channel>/gi;
  let m: RegExpExecArray | null;
  while ((m = chRegex.exec(xmlText)) !== null) {
    const chId = m[1].trim();
    const dn = m[2].match(/<display-name[^>]*>([\s\S]*?)<\/display-name>/i)?.[1]?.trim();
    if (chId && dn) channelNames.set(chId, unescapeXml(dn));
  }

  const rows: EpgProgrammeRow[] = [];
  const progRegex = /<programme\s+([^>]*)>([\s\S]*?)<\/programme>/gi;
  while ((m = progRegex.exec(xmlText)) !== null) {
    const attrs = m[1];
    const body = m[2];
    const chId = attrs.match(/channel="([^"]+)"/i)?.[1]?.trim();
    const startRaw = attrs.match(/start="([^"]+)"/i)?.[1];
    const stopRaw = attrs.match(/stop="([^"]+)"/i)?.[1];
    if (!chId || !startRaw || !stopRaw) continue;
    const startDt = parseXmltvDate(startRaw);
    const stopDt = parseXmltvDate(stopRaw);
    if (!startDt || !stopDt || stopDt.getTime() < minEnd || startDt.getTime() > maxStart) continue;

    const titleRaw = body.match(/<title[^>]*>([\s\S]*?)<\/title>/i)?.[1]?.trim();
    if (!titleRaw) continue;
    const title = unescapeXml(titleRaw);
    const descRaw = body.match(/<desc[^>]*>([\s\S]*?)<\/desc>/i)?.[1]?.trim();
    const catRaw = body.match(/<category[^>]*>([\s\S]*?)<\/category>/i)?.[1]?.trim();
    const displayName = channelNames.get(chId) ?? chId;
    const canonical = normalizeCanonicalKey(displayName, chId);

    rows.push({
      id: `${chId}_${startDt.getTime()}`,
      channel_epg_id: chId,
      channel_display_name: displayName,
      canonical_key: canonical,
      title,
      description: descRaw ? unescapeXml(descRaw) : null,
      category: catRaw ? unescapeXml(catRaw) : null,
      start_at: startDt.toISOString(),
      end_at: stopDt.toISOString(),
      is_football_match: /league|cup|vs|match|دوري|مباراة|كأس|football/i.test(`${title} ${catRaw ?? ""}`),
    });
  }
  return rows;
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (!isAuthorizedWorkerRequest(req)) {
    return jsonResponse({ error: "Unauthorized worker invocation" }, 401);
  }

  const supabaseUrl = Deno.env.get("SUPABASE_URL")!;
  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
  const supabase = createClient(supabaseUrl, serviceRoleKey, { auth: { persistSession: false } });

  try {
    // 1. Fetch iptv-org metadata + full directory
    const [channelsRes, logosRes, streamsRes] = await Promise.all([
      fetch("https://iptv-org.github.io/api/channels.json"),
      fetch("https://iptv-org.github.io/api/logos.json"),
      fetch("https://iptv-org.github.io/api/streams.json"),
    ]);

    const channelsMeta = channelsRes.ok ? ((await channelsRes.json()) as IptvOrgChannelMeta[]) : [];
    const logosMeta = logosRes.ok ? ((await logosRes.json()) as IptvOrgLogo[]) : [];
    const streamsMeta = streamsRes.ok ? ((await streamsRes.json()) as IptvOrgStream[]) : [];

    const channelMap = new Map<string, IptvOrgChannelMeta>();
    for (const c of channelsMeta) {
      if (!c.is_nsfw && c.id) channelMap.set(c.id, c);
    }

    const logoMap = new Map<string, string>();
    for (const l of logosMeta) {
      if (l.channel && l.url && isSafePublicHttpUrl(l.url) && !logoMap.has(l.channel)) {
        logoMap.set(l.channel, l.url);
      }
    }

    // 2. Fetch curated M3U feeds in parallel
    const curatedResults = await Promise.allSettled(
      CURATED_M3U_SOURCES.map(async (src) => {
        const resp = await fetch(src.url);
        if (!resp.ok) return { repo: src.repo, entries: [] };
        const text = await resp.text();
        return { repo: src.repo, entries: parseM3uText(text) };
      })
    );

    // 3. Fetch & parse XMLTV EPG on server
    let epgRows: EpgProgrammeRow[] = [];
    for (const epgUrl of EPG_XML_SOURCES) {
      try {
        const epgResp = await fetch(epgUrl);
        if (epgResp.ok) {
          const xml = await epgResp.text();
          epgRows = parseLightweightXmltv(xml);
          if (epgRows.length > 0) break;
        }
      } catch {
        // try next source
      }
    }

    // Build EPG quick lookup by epgId and canonicalKey
    const nowMs = Date.now();
    const epgByKey = new Map<string, EpgProgrammeRow[]>();
    for (const row of epgRows) {
      const k1 = row.channel_epg_id.toLowerCase();
      const k2 = row.canonical_key.toLowerCase();
      if (!epgByKey.has(k1)) epgByKey.set(k1, []);
      if (!epgByKey.has(k2)) epgByKey.set(k2, []);
      epgByKey.get(k1)!.push(row);
      if (k2 !== k1) epgByKey.get(k2)!.push(row);
    }

    const seenUrls = new Set<string>();
    const channelRecords: Record<string, unknown>[] = [];
    const MAX_CHANNELS = 26_000;

    async function addCandidate(params: {
      name: string;
      streamUrl: string;
      logoUrl?: string | null;
      rawCategory?: string | null;
      countryCode?: string | null;
      languageCode?: string | null;
      tvgId?: string | null;
      sourceRepo: string;
      userAgent?: string | null;
      referer?: string | null;
    }) {
      const cleanUrl = params.streamUrl.trim();
      if (!isSafePublicHttpUrl(cleanUrl) || seenUrls.has(cleanUrl)) return;
      const cls = classifyChannel({
        name: params.name,
        rawCategory: params.rawCategory,
        countryCode: params.countryCode,
        languageCode: params.languageCode,
        tvgId: params.tvgId,
        streamUrl: cleanUrl,
      });
      if (cls.playbackStatus === "UNSUPPORTED") return;
      seenUrls.add(cleanUrl);

      const epgList =
        (params.tvgId ? epgByKey.get(params.tvgId.toLowerCase()) : undefined) ??
        epgByKey.get(cls.canonicalKey.toLowerCase()) ??
        [];
      const sortedEpg = [...epgList].sort((a, b) => Date.parse(a.start_at) - Date.parse(b.start_at));
      const nowProg = sortedEpg.find((p) => nowMs >= Date.parse(p.start_at) && nowMs <= Date.parse(p.end_at)) ?? null;
      const nextProg = sortedEpg.find((p) => Date.parse(p.start_at) > nowMs) ?? null;

      channelRecords.push({
        id: await stableChannelId(cleanUrl),
        canonical_key: cls.canonicalKey,
        name: params.name.trim() || "Live TV",
        original_name: null,
        logo_url: params.logoUrl || (params.tvgId ? logoMap.get(params.tvgId) ?? null : null),
        stream_url: cleanUrl,
        category: cls.category,
        country_code: cls.countryCode,
        country_name: cls.countryName,
        country_region: cls.countryRegion,
        language_code: cls.languageCode,
        language_name: cls.languageName,
        stream_format: cls.streamFormat,
        source_repo: params.sourceRepo,
        verified_competitions: cls.verifiedCompetitions,
        playback_status: cls.playbackStatus,
        is_arabic: cls.isArabic,
        tvg_id: params.tvgId ?? null,
        is_sports: cls.isSports,
        is_football: cls.isFootball,
        is_priority: cls.isPriority,
        priority_tier: cls.priorityTier,
        priority_rank: cls.priorityRank,
        user_agent: params.userAgent ?? null,
        referer: params.referer ?? null,
        headers_json: {},
        now_playing_title: nowProg?.title ?? null,
        now_playing_description: nowProg?.description ?? null,
        now_playing_start_at: nowProg?.start_at ?? null,
        now_playing_end_at: nowProg?.end_at ?? null,
        next_up_title: nextProg?.title ?? null,
        next_up_start_at: nextProg?.start_at ?? null,
        epg_updated_at: nowProg || nextProg ? new Date(nowMs).toISOString() : null,
        is_active: true,
        updated_at: new Date(nowMs).toISOString(),
      });
    }

    // Add curated repos first so priority channels get curated metadata first
    for (const outcome of curatedResults) {
      if (outcome.status !== "fulfilled") continue;
      for (const entry of outcome.value.entries) {
        if (channelRecords.length >= MAX_CHANNELS) break;
        await addCandidate({
          name: entry.name,
          streamUrl: entry.streamUrl,
          logoUrl: entry.logoUrl,
          rawCategory: entry.category,
          countryCode: entry.countryCode,
          languageCode: entry.languageCode,
          tvgId: entry.tvgId,
          sourceRepo: outcome.value.repo,
          userAgent: entry.userAgent,
          referer: entry.referer,
        });
      }
    }

    // Add remaining iptv-org streams (~24,000+ public channels)
    for (const s of streamsMeta) {
      if (channelRecords.length >= MAX_CHANNELS) break;
      const meta = s.channel ? channelMap.get(s.channel) : undefined;
      if (meta?.is_nsfw) continue;
      const name = meta?.name || s.title || s.channel?.split(".")[0] || "Live TV";
      await addCandidate({
        name,
        streamUrl: s.url,
        logoUrl: s.channel ? logoMap.get(s.channel) ?? null : null,
        rawCategory: meta?.categories?.[0] ?? "General",
        countryCode: meta?.country ?? null,
        tvgId: s.channel ?? null,
        sourceRepo: "iptv-org/iptv",
        userAgent: s.user_agent ?? null,
        referer: s.referrer ?? null,
      });
    }

    // 4. Batch upsert channels into Postgres (preserve server-side health fields via selective upsert)
    const BATCH = 500;
    for (let i = 0; i < channelRecords.length; i += BATCH) {
      const slice = channelRecords.slice(i, i + BATCH);
      const { error } = await supabase
        .from("public_iptv_channels")
        .upsert(slice, { onConflict: "stream_url" });
      if (error) throw error;
    }

    // 5. Upsert EPG programmes (bounded to upcoming/current window)
    if (epgRows.length > 0) {
      await supabase.from("epg_programmes").delete().lt("end_at", new Date(nowMs - 6 * 3600_000).toISOString());
      for (let i = 0; i < epgRows.length; i += BATCH) {
        const slice = epgRows.slice(i, i + BATCH);
        const { error } = await supabase.from("epg_programmes").upsert(slice, { onConflict: "id" });
        if (error) throw error;
      }
    }

    const priorityCount = channelRecords.filter((r) => r.is_priority === true).length;
    return jsonResponse({
      status: "ok",
      totalUpserted: channelRecords.length,
      priorityChannels: priorityCount,
      remoteCatalogChannels: channelRecords.length - priorityCount,
      epgProgrammes: epgRows.length,
    });
  } catch (err) {
    return jsonResponse({ error: String(err) }, 500);
  }
});
