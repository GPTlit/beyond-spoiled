import { SupabaseClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";
import { VerifiedUser, writeAuditLog } from "./beyondAuth.ts";
import { dispatchPushToUsers, grantSubscriptionDuration } from "./beyondBusiness.ts";
import { computeProposalHash, fenceUntrustedWebText, safePublicFetch, validatePublicHttpUrl } from "./aiSecurity.ts";
import { executeCustomApiTool, ProviderRecord, resolveCandidateProviders, runImageGeneration, ToolDefinition } from "./aiProviders.ts";

export function makeSafeCategorySlug(name: string, providedSlug?: unknown): string {
  const rawProvided = typeof providedSlug === "string" ? providedSlug.trim() : "";
  if (rawProvided.length > 0) {
    const clean = rawProvided.toLowerCase().replace(/[^a-z0-9_-]+/g, "-").replace(/^-|-$/g, "");
    if (clean.length > 0) return clean;
  }
  const ascii = name.toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "");
  if (ascii.length >= 2) return ascii;
  let hash = 0;
  for (let i = 0; i < name.length; i++) {
    hash = ((hash << 5) - hash + name.charCodeAt(i)) | 0;
  }
  return `cat_${Math.abs(hash).toString(36)}_${name.length}`;
}

export function makeSafeChannelKey(name: string, providedKey?: unknown): string {
  const rawProvided = typeof providedKey === "string" ? providedKey.trim() : "";
  if (rawProvided.length > 0) {
    const clean = rawProvided.toLowerCase().replace(/[^a-z0-9_]+/g, "_").replace(/^_+|_+$/g, "");
    if (clean.length > 0) return clean;
  }
  const ascii = name.toLowerCase().replace(/[^a-z0-9]+/g, "_").replace(/^_+|_+$/g, "");
  if (ascii.length >= 2) return ascii;
  let hash = 0;
  for (let i = 0; i < name.length; i++) {
    hash = ((hash << 5) - hash + name.charCodeAt(i)) | 0;
  }
  return `ch_${Math.abs(hash).toString(36)}_${name.length}`;
}

export interface ExecutedToolLog {
  id: string;
  name: string;
  summary: string;
  isError: boolean;
}

export interface CitationItem {
  title: string;
  url: string;
  snippet: string;
}

export async function bumpCmsVersion(supabase: SupabaseClient): Promise<number> {
  const { data: cfg } = await supabase
    .from("beyond_global_config")
    .select("*")
    .eq("id", "default")
    .maybeSingle();
  const nextVer = (Number(cfg?.channels_cms_version ?? 1) || 1) + 1;
  const nowIso = new Date().toISOString();
  if (cfg) {
    const { error } = await supabase
      .from("beyond_global_config")
      .update({ channels_cms_version: nextVer, updated_at: nowIso })
      .eq("id", "default");
    if (error) throw error;
  } else {
    const { error } = await supabase
      .from("beyond_global_config")
      .upsert(
        {
          id: "default",
          channels_cms_version: nextVer,
          updated_at: nowIso,
        },
        { onConflict: "id" }
      );
    if (error) throw error;
  }
  return nextVer;
}

export async function recordChannelVersionSnapshot(
  supabase: SupabaseClient,
  channelId: string,
  changedBy: string,
  reason: string
): Promise<number> {
  const [{ data: channel }, { data: sources }] = await Promise.all([
    supabase.from("beyond_managed_channels").select("*").eq("id", channelId).maybeSingle(),
    supabase.from("beyond_managed_channel_sources").select("*").eq("channel_id", channelId).order("priority_order"),
  ]);
  if (!channel) return 1;
  const nextVer = (Number(channel.active_version ?? 1) || 1) + 1;
  await supabase
    .from("beyond_managed_channels")
    .update({ active_version: nextVer, updated_at: new Date().toISOString() })
    .eq("id", channelId);
  await supabase.from("beyond_channel_config_versions").insert({
    channel_id: channelId,
    version_number: nextVer,
    snapshot_json: { channel, sources: sources ?? [] },
    changed_by: changedBy,
    change_reason: reason.slice(0, 300),
  });
  return nextVer;
}

export async function listCmsBundle(supabase: SupabaseClient) {
  const [{ data: globalCfg }, { data: categories }, { data: channels }, { data: sources }, { data: versions }] =
    await Promise.all([
      supabase.from("beyond_global_config").select("channels_master_enabled, channels_cms_version").eq("id", "default").maybeSingle(),
      supabase.from("beyond_channel_categories").select("*").order("display_order").order("name"),
      supabase.from("beyond_managed_channels").select("*").order("sort_order").order("name"),
      supabase.from("beyond_managed_channel_sources").select("*").order("priority_order").order("created_at"),
      supabase.from("beyond_channel_config_versions").select("*").order("created_at", { ascending: false }).limit(80),
    ]);

  const sourcesByChannel = new Map<string, any[]>();
  for (const s of sources ?? []) {
    const arr = sourcesByChannel.get(String(s.channel_id)) ?? [];
    arr.push(s);
    sourcesByChannel.set(String(s.channel_id), arr);
  }
  const versionsByChannel = new Map<string, any[]>();
  for (const v of versions ?? []) {
    const arr = versionsByChannel.get(String(v.channel_id)) ?? [];
    if (arr.length < 10) arr.push(v);
    versionsByChannel.set(String(v.channel_id), arr);
  }

  const enrichedChannels = (channels ?? []).map((ch: any) => ({
    ...ch,
    sources: sourcesByChannel.get(String(ch.id)) ?? [],
    versions: versionsByChannel.get(String(ch.id)) ?? [],
  }));

  return {
    channelsMasterEnabled: globalCfg?.channels_master_enabled !== false,
    channelsCmsVersion: Number(globalCfg?.channels_cms_version ?? 1) || 1,
    categories: categories ?? [],
    channels: enrichedChannels,
  };
}

export async function inspectStreamOrPlayerUrl(
  rawUrl: string,
  customHeaders: Record<string, string> = {}
) {
  const valid = validatePublicHttpUrl(rawUrl);
  if (!valid.ok) {
    return { ok: false, url: rawUrl, classification: "INVALID", error: valid.reason };
  }
  const start = Date.now();
  const headers: Record<string, string> = {
    "User-Agent": customHeaders["User-Agent"] || customHeaders["user-agent"] || "BeyondInspector/1.0",
    Accept: "*/*",
    ...customHeaders,
  };

  try {
    const { response, finalUrl, redirectChain } = await safePublicFetch(rawUrl, { method: "GET", headers }, 10_000);
    const latencyMs = Math.max(1, Date.now() - start);
    const contentType = (response.headers.get("content-type") ?? "").toLowerCase();
    const reader = response.body?.getReader();
    let sampleText = "";
    if (reader) {
      const chunks: Uint8Array[] = [];
      let total = 0;
      while (total < 48_000) {
        const { done, value } = await reader.read();
        if (done || !value) break;
        chunks.push(value);
        total += value.length;
      }
      await response.body?.cancel();
      const merged = new Uint8Array(total);
      let off = 0;
      for (const c of chunks) {
        merged.set(c, off);
        off += c.length;
      }
      sampleText = new TextDecoder().decode(merged);
    }

    const isHtml = contentType.includes("text/html") || /<!doctype\s+html|<html[\s>]/i.test(sampleText.slice(0, 600));
    const isHls = contentType.includes("mpegurl") || sampleText.includes("#EXTM3U");
    const isDash = contentType.includes("dash+xml") || /<MPD[\s>]/i.test(sampleText.slice(0, 800));
    const hasSeparateAudioTrack = isHls && /#EXT-X-MEDIA:[^\n]*TYPE=AUDIO/i.test(sampleText);
    const isDrmSignaled =
      /#EXT-X-KEY:[^\n]*METHOD=(SAMPLE-AES|AES-128|FAIRPLAY)/i.test(sampleText) ||
      /ContentProtection/i.test(sampleText);

    const detectedMediaHints: string[] = [];
    if (isHtml) {
      const m3u8Matches = sampleText.match(/https?:\/\/[^\s"'<>\\]+\.m3u8[^\s"'<>\\]*/gi) ?? [];
      const mpdMatches = sampleText.match(/https?:\/\/[^\s"'<>\\]+\.mpd[^\s"'<>\\]*/gi) ?? [];
      const mp4Matches = sampleText.match(/https?:\/\/[^\s"'<>\\]+\.mp4[^\s"'<>\\]*/gi) ?? [];
      for (const hit of [...m3u8Matches, ...mpdMatches, ...mp4Matches]) {
        if (!detectedMediaHints.includes(hit) && detectedMediaHints.length < 8) {
          detectedMediaHints.push(hit);
        }
      }
    }

    let classification = "DIRECT_MEDIA";
    if (!response.ok) classification = `HTTP_ERROR_${response.status}`;
    else if (isHtml) classification = "HTML_PLAYER_PAGE";
    else if (isHls) classification = hasSeparateAudioTrack ? "HLS_AUDIO_VIDEO_PLAYLIST" : "HLS_STREAM";
    else if (isDash) classification = "DASH_STREAM";
    else if (contentType.startsWith("video/") || contentType.includes("mp2t") || contentType.includes("octet-stream")) {
      classification = "VIDEO_STREAM";
    } else if (contentType.startsWith("audio/")) {
      classification = "AUDIO_ONLY_STREAM";
    }

    return {
      ok: response.ok && !isHtml,
      statusCode: response.status,
      latencyMs,
      finalUrl,
      redirectChain,
      contentType,
      classification,
      isHtmlPage: isHtml,
      isHlsPlaylist: isHls,
      isDashManifest: isDash,
      hasSeparateAudioTrack,
      isDrmSignaled,
      detectedMediaHints,
      sampleExcerpt: isHtml ? fenceUntrustedWebText(finalUrl, sampleText.replace(/<[^>]+>/g, " ").replace(/\s+/g, " "), 1500) : sampleText.slice(0, 800),
      recommendedHeaders: customHeaders["Referer"] || customHeaders["User-Agent"] ? customHeaders : undefined,
    };
  } catch (err) {
    return {
      ok: false,
      url: rawUrl,
      classification: "UNREACHABLE",
      error: err instanceof Error ? err.message : String(err),
    };
  }
}

export async function runChannelMonitoring(
  supabase: SupabaseClient,
  runType: "SCHEDULED" | "ON_DEMAND" | "AI_CHECK" = "ON_DEMAND",
  notifyAdmin = false,
  adminUserIds: string[] = []
) {
  const { data: sources } = await supabase
    .from("beyond_managed_channel_sources")
    .select("id, channel_id, label, stream_url, referer, user_agent, headers_json, is_enabled, health_status")
    .eq("is_enabled", true)
    .limit(60);

  const { data: channels } = await supabase
    .from("beyond_managed_channels")
    .select("id, name, is_published, is_enabled");

  const chMap = new Map<string, any>();
  for (const c of channels ?? []) chMap.set(String(c.id), c);

  const rows = sources ?? [];
  let working = 0;
  let offline = 0;
  let unstable = 0;
  let changed = 0;
  const offlineItems: any[] = [];
  const unstableItems: any[] = [];
  const nowIso = new Date().toISOString();
  const channelWorstStatus = new Map<string, string>();

  const CHUNK = 6;
  for (let i = 0; i < rows.length; i += CHUNK) {
    const slice = rows.slice(i, i + CHUNK);
    await Promise.all(
      slice.map(async (src: any) => {
        const hdrs: Record<string, string> = { ...(src.headers_json ?? {}) };
        if (src.referer) hdrs["Referer"] = src.referer;
        if (src.user_agent) hdrs["User-Agent"] = src.user_agent;
        const probe = await inspectStreamOrPlayerUrl(String(src.stream_url), hdrs);
        let nextStatus = "UNAVAILABLE";
        if (probe.ok) {
          nextStatus = (probe.latencyMs ?? 0) > 3500 ? "UNSTABLE" : "WORKING";
        } else if (probe.isHtmlPage) {
          nextStatus = "HTML_PAGE";
        }
        if (nextStatus === "WORKING") working++;
        else if (nextStatus === "UNSTABLE") {
          unstable++;
          unstableItems.push({ channelName: chMap.get(String(src.channel_id))?.name ?? src.channel_id, sourceLabel: src.label, latencyMs: probe.latencyMs });
        } else {
          offline++;
          offlineItems.push({
            channelName: chMap.get(String(src.channel_id))?.name ?? src.channel_id,
            sourceLabel: src.label,
            status: nextStatus,
            error: probe.error ?? `HTTP ${probe.statusCode ?? "?"}`,
          });
        }
        if (src.health_status && src.health_status !== "UNVERIFIED" && src.health_status !== nextStatus) {
          changed++;
        }

        const prevChStatus = channelWorstStatus.get(String(src.channel_id));
        if (nextStatus === "WORKING" || !prevChStatus) {
          channelWorstStatus.set(String(src.channel_id), nextStatus);
        }

        await supabase
          .from("beyond_managed_channel_sources")
          .update({
            health_status: nextStatus,
            last_status_code: probe.statusCode ?? null,
            last_latency_ms: probe.latencyMs ?? null,
            last_error: probe.ok ? null : (probe.error ?? probe.classification ?? "Unreachable"),
            last_checked_at: nowIso,
            updated_at: nowIso,
          })
          .eq("id", src.id);
      })
    );
  }

  for (const [chId, st] of channelWorstStatus.entries()) {
    await supabase
      .from("beyond_managed_channels")
      .update({ health_status: st, last_checked_at: nowIso })
      .eq("id", chId);
  }

  const summaryText = rows.length === 0
    ? "No enabled managed channel sources found to check."
    : `Checked ${rows.length} sources: ${working} working, ${unstable} unstable, ${offline} offline (${changed} status changes).`;

  const { data: report } = await supabase
    .from("beyond_channel_health_reports")
    .insert({
      run_type: runType,
      summary_text: summaryText,
      total_checked: rows.length,
      working_count: working,
      offline_count: offline,
      unstable_count: unstable,
      changed_count: changed,
      report_json: { offlineItems, unstableItems },
    })
    .select("*")
    .single();

  if (notifyAdmin && adminUserIds.length > 0 && (offline > 0 || unstable > 0 || runType === "SCHEDULED")) {
    await dispatchPushToUsers(supabase, {
      userIds: adminUserIds,
      categoryKey: "admin_monitor",
      dedupePrefix: `ai_mon_${Date.now()}`,
      title: offline > 0 ? `Beyond Channel Alert: ${offline} Offline` : "Beyond Channel Monitor Report",
      body: summaryText,
      deepLinkType: "ADMIN_PANEL",
      deepLinkId: "ai_assistant",
      bypassPreferences: true,
    });
  }

  return report;
}

export const AI_TOOL_DEFINITIONS: ToolDefinition[] = [
  {
    name: "list_channels_cms",
    description: "Inspect managed Beyond channel categories, master switch state, channels, sources, and public directory counts.",
    parameters: {
      type: "object",
      properties: {
        query: { type: "string", description: "Optional search filter on channel name or category" },
      },
    },
  },
  {
    name: "inspect_stream_url",
    description: "Inspect a stream URL or HTML player URL safely to detect HLS/DASH/video/audio media vs HTML player pages, latency, redirects, and needed HTTP headers.",
    parameters: {
      type: "object",
      properties: {
        url: { type: "string", description: "Public http/https stream or player page URL" },
        referer: { type: "string", description: "Optional Referer header" },
        userAgent: { type: "string", description: "Optional User-Agent header" },
      },
      required: ["url"],
    },
  },
  {
    name: "check_all_channels_health",
    description: "Run an on-demand health check on all enabled managed channel sources and save a health report.",
    parameters: {
      type: "object",
      properties: {},
    },
  },
  {
    name: "compare_channel_configs",
    description: "Read saved configuration version snapshots for a managed channel to compare changes.",
    parameters: {
      type: "object",
      properties: {
        channelId: { type: "string", description: "UUID of the managed channel" },
      },
      required: ["channelId"],
    },
  },
  {
    name: "inspect_football_system",
    description: "Inspect Beyond football sync metadata, live/today/upcoming fixture counts, and highlights status.",
    parameters: { type: "object", properties: {} },
  },
  {
    name: "inspect_subscriptions_users",
    description: "Inspect user counts, active subscriptions, pending payments, plans, or search a specific user by email/name.",
    parameters: {
      type: "object",
      properties: {
        query: { type: "string", description: "Optional user search query" },
      },
    },
  },
  {
    name: "inspect_app_config",
    description: "Inspect Beyond global config, app version policy, and feature access rules.",
    parameters: { type: "object", properties: {} },
  },
  {
    name: "web_search",
    description: "Search public web information and documentation with citations.",
    parameters: {
      type: "object",
      properties: {
        query: { type: "string", description: "Search query" },
      },
      required: ["query"],
    },
  },
  {
    name: "web_fetch",
    description: "Fetch and summarize a public http/https webpage or API documentation URL with citations.",
    parameters: {
      type: "object",
      properties: {
        url: { type: "string", description: "Public URL to fetch" },
      },
      required: ["url"],
    },
  },
  {
    name: "call_custom_api_tool",
    description: "Call one of the admin's configured Custom Non-AI APIs / Tool Integrations by provider name or ID.",
    parameters: {
      type: "object",
      properties: {
        providerNameOrId: { type: "string" },
        pathOrUrl: { type: "string", description: "Relative endpoint path or full URL on the configured API" },
        method: { type: "string", description: "GET or POST" },
      },
      required: ["providerNameOrId"],
    },
  },
  {
    name: "save_memory",
    description: "Persist an important admin instruction, architecture preference, or rule in Beyond AI memory.",
    parameters: {
      type: "object",
      properties: {
        memoryKey: { type: "string", description: "Short unique slug key" },
        content: { type: "string", description: "Memory note content" },
        scope: { type: "string", description: "global | architecture | preferences | decisions" },
      },
      required: ["memoryKey", "content"],
    },
  },
  {
    name: "run_full_system_inspection",
    description: "Run an on-demand inspection of Beyond channels, football data, payments backlog, notifications, and AI providers.",
    parameters: { type: "object", properties: {} },
  },
  {
    name: "generate_image",
    description: "Generate an image (poster, channel logo, banner, sports artwork, illustration) directly inside chat whenever the admin asks to create, draw, or generate a picture/logo/banner.",
    parameters: {
      type: "object",
      properties: {
        prompt: { type: "string", description: "Detailed visual prompt for the image to generate" },
      },
      required: ["prompt"],
    },
  },
  {
    name: "propose_admin_change",
    description: "Propose a structured mutating or administrative change for mandatory admin approval. Never apply production mutations without calling this tool first.",
    parameters: {
      type: "object",
      properties: {
        actionType: {
          type: "string",
          description: "create_category | update_category | toggle_category | delete_category | set_channels_master_switch | create_channel | update_channel | toggle_channel_publish | delete_channel | add_channel_source | update_channel_source | toggle_channel_source | delete_channel_source | rollback_channel_version | publish_patch_release | manage_user_subscription | update_feature_rule | update_global_config | send_admin_notification",
        },
        title: { type: "string", description: "Short clear title of the proposed change" },
        why: { type: "string", description: "Clear reason why this change is proposed" },
        affectedTarget: { type: "string", description: "Exact target entity/channel/category/user affected" },
        beforeConfig: { type: "object", description: "Current configuration before change" },
        afterConfig: { type: "object", description: "Exact payload configuration to apply on approval" },
        evidence: { type: "object", description: "Stream probe / inspection evidence supporting the change" },
        consequences: { type: "string", description: "User-visible & system impact once approved" },
      },
      required: ["actionType", "title", "why", "affectedTarget", "afterConfig", "consequences"],
    },
  },
];

export async function executeAiTool(params: {
  supabase: SupabaseClient;
  verified: VerifiedUser;
  conversationId: string;
  toolName: string;
  args: Record<string, unknown>;
  allProviders: ProviderRecord[];
  activeProviderId?: string | null;
}): Promise<{
  outputJson: string;
  logSummary: string;
  isError: boolean;
  createdProposal?: any;
  citations?: CitationItem[];
  generatedImage?: { dataUrl?: string; remoteUrl?: string; caption: string };
}> {
  const { supabase, verified, conversationId, toolName, args, allProviders, activeProviderId } = params;

  try {
    switch (toolName) {
      case "list_channels_cms": {
        const bundle = await listCmsBundle(supabase);
        const q = String(args.query ?? "").trim().toLowerCase();
        const filteredChannels = q
          ? bundle.channels.filter((c: any) =>
              String(c.name).toLowerCase().includes(q) ||
              String(c.channel_key).toLowerCase().includes(q)
            )
          : bundle.channels;
        const { count: publicCount } = await supabase
          .from("public_iptv_channels")
          .select("id", { count: "exact", head: true })
          .eq("is_active", true);

        return {
          outputJson: JSON.stringify({
            channelsMasterEnabled: bundle.channelsMasterEnabled,
            channelsCmsVersion: bundle.channelsCmsVersion,
            categories: bundle.categories,
            managedChannelsCount: filteredChannels.length,
            managedChannels: filteredChannels.slice(0, 40),
            publicDirectoryCount: publicCount ?? 0,
          }),
          logSummary: `Inspected ${filteredChannels.length} managed channels & ${bundle.categories.length} categories`,
          isError: false,
        };
      }

      case "inspect_stream_url": {
        const url = String(args.url ?? "").trim();
        const headers: Record<string, string> = {};
        if (typeof args.referer === "string" && args.referer.trim()) headers["Referer"] = args.referer.trim();
        if (typeof args.userAgent === "string" && args.userAgent.trim()) headers["User-Agent"] = args.userAgent.trim();
        const res = await inspectStreamOrPlayerUrl(url, headers);
        return {
          outputJson: JSON.stringify(res),
          logSummary: `Stream check: ${res.classification} (${url.slice(0, 42)})`,
          isError: !res.ok && res.classification === "INVALID",
        };
      }

      case "check_all_channels_health": {
        const report = await runChannelMonitoring(supabase, "AI_CHECK", false, []);
        return {
          outputJson: JSON.stringify(report),
          logSummary: String(report?.summary_text ?? "Health check complete"),
          isError: false,
        };
      }

      case "compare_channel_configs": {
        const channelId = String(args.channelId ?? "").trim();
        const { data: versions } = await supabase
          .from("beyond_channel_config_versions")
          .select("*")
          .eq("channel_id", channelId)
          .order("version_number", { ascending: false })
          .limit(5);
        return {
          outputJson: JSON.stringify({ versions: versions ?? [] }),
          logSummary: `Loaded ${(versions ?? []).length} config versions`,
          isError: false,
        };
      }

      case "inspect_football_system": {
        const [{ data: meta }, { count: liveCount }, { count: totalFixtures }, { count: leaguesCount }] = await Promise.all([
          supabase.from("football_sync_meta").select("*").eq("id", "soccer").maybeSingle(),
          supabase.from("football_fixtures").select("id", { count: "exact", head: true }).eq("status", "LIVE"),
          supabase.from("football_fixtures").select("id", { count: "exact", head: true }),
          supabase.from("football_leagues").select("slug", { count: "exact", head: true }).eq("active", true),
        ]);
        return {
          outputJson: JSON.stringify({
            meta: meta ?? null,
            liveFixturesCount: liveCount ?? 0,
            totalFixturesCount: totalFixtures ?? 0,
            activeLeaguesCount: leaguesCount ?? 0,
          }),
          logSummary: `Football: ${liveCount ?? 0} live, ${totalFixtures ?? 0} total fixtures`,
          isError: false,
        };
      }

      case "inspect_subscriptions_users": {
        const q = String(args.query ?? "").trim();
        let usersQuery = supabase.from("beyond_users").select("user_id, email, display_name, account_status, country_code, last_active_at").limit(20);
        if (q) {
          usersQuery = usersQuery.or(`email.ilike.%${q}%,display_name.ilike.%${q}%`);
        }
        const [{ count: totalUsers }, { count: activeSubs }, { count: pendingPayments }, { data: plans }, { data: matchedUsers }] =
          await Promise.all([
            supabase.from("beyond_users").select("user_id", { count: "exact", head: true }),
            supabase.from("beyond_user_subscriptions").select("id", { count: "exact", head: true }).in("status", ["ACTIVE", "TRIAL"]).gt("expires_at", new Date().toISOString()),
            supabase.from("beyond_bankily_payments").select("id", { count: "exact", head: true }).in("status", ["PENDING", "NEEDS_MORE_PROOF"]),
            supabase.from("beyond_subscription_plans").select("plan_key, title, price_usd, price_mru, is_active").order("sort_order"),
            usersQuery,
          ]);
        return {
          outputJson: JSON.stringify({
            totalUsers: totalUsers ?? 0,
            activeSubscriptions: activeSubs ?? 0,
            pendingPayments: pendingPayments ?? 0,
            plans: plans ?? [],
            matchedUsers: matchedUsers ?? [],
          }),
          logSummary: `Users: ${totalUsers ?? 0}, Active subs: ${activeSubs ?? 0}, Pending payments: ${pendingPayments ?? 0}`,
          isError: false,
        };
      }

      case "inspect_app_config": {
        const [{ data: globalCfg }, { data: ver }, { data: features }] = await Promise.all([
          supabase.from("beyond_global_config").select("*").eq("id", "default").maybeSingle(),
          supabase.from("beyond_app_version_policies").select("*").eq("platform", "android").maybeSingle(),
          supabase.from("beyond_feature_permissions").select("*"),
        ]);
        return {
          outputJson: JSON.stringify({ globalConfig: globalCfg, versionPolicy: ver, featurePermissions: features ?? [] }),
          logSummary: "Inspected global config, version policy, and features",
          isError: false,
        };
      }

      case "web_search": {
        const q = String(args.query ?? "").trim();
        if (!q) return { outputJson: JSON.stringify({ error: "Empty query" }), logSummary: "Search error", isError: true };
        const ddgUrl = `https://html.duckduckgo.com/html/?q=${encodeURIComponent(q)}`;
        const { response } = await safePublicFetch(
          ddgUrl,
          { method: "GET", headers: { "User-Agent": "BeyondAdminResearch/1.0" } },
          10_000
        );
        const html = await response.text();
        const citations: CitationItem[] = [];
        const linkRegex = /<a[^>]*class="result__a"[^>]*href="([^"]+)"[^>]*>([\s\S]*?)<\/a>/gi;
        let m: RegExpExecArray | null;
        while ((m = linkRegex.exec(html)) !== null && citations.length < 5) {
          let rawHref = m[1].replace(/&amp;/g, "&");
          const uddgMatch = /[?&]uddg=([^&]+)/.exec(rawHref);
          if (uddgMatch) rawHref = decodeURIComponent(uddgMatch[1]);
          const title = m[2].replace(/<[^>]+>/g, "").replace(/\s+/g, " ").trim();
          if (validatePublicHttpUrl(rawHref).ok && title) {
            citations.push({ title, url: rawHref, snippet: "" });
          }
        }
        return {
          outputJson: fenceUntrustedWebText(`search:${q}`, JSON.stringify({ query: q, results: citations })),
          logSummary: `Web search (${citations.length} sources): ${q}`,
          isError: false,
          citations,
        };
      }

      case "web_fetch": {
        const targetUrl = String(args.url ?? "").trim();
        const { response, finalUrl } = await safePublicFetch(
          targetUrl,
          { method: "GET", headers: { "User-Agent": "BeyondAdminResearch/1.0" } },
          10_000
        );
        const raw = await response.text();
        const textOnly = raw
          .replace(/<script[\s\S]*?<\/script>/gi, " ")
          .replace(/<style[\s\S]*?<\/style>/gi, " ")
          .replace(/<[^>]+>/g, " ")
          .replace(/\s+/g, " ")
          .trim();
        const citation: CitationItem = { title: finalUrl, url: finalUrl, snippet: textOnly.slice(0, 180) };
        return {
          outputJson: fenceUntrustedWebText(finalUrl, textOnly, 8000),
          logSummary: `Fetched ${finalUrl}`,
          isError: false,
          citations: [citation],
        };
      }

      case "call_custom_api_tool": {
        const needle = String(args.providerNameOrId ?? "").trim().toLowerCase();
        const provider = allProviders.find(
          (p) =>
            p.is_enabled &&
            p.provider_kind === "CUSTOM_API_TOOL" &&
            (p.id.toLowerCase() === needle || p.name.toLowerCase().includes(needle))
        );
        if (!provider) {
          return {
            outputJson: JSON.stringify({ error: `No enabled Custom API integration matching "${needle}" found.` }),
            logSummary: "Custom API not found",
            isError: true,
          };
        }
        const res = await executeCustomApiTool(
          provider,
          String(args.pathOrUrl ?? ""),
          String(args.method ?? "GET")
        );
        return {
          outputJson: fenceUntrustedWebText(res.url, res.bodyText, 8000),
          logSummary: `Called ${provider.name} (HTTP ${res.status})`,
          isError: res.status >= 400,
        };
      }

      case "save_memory": {
        const memoryKey = String(args.memoryKey ?? "").trim().toLowerCase().replace(/[^a-z0-9_-]/g, "_");
        const content = String(args.content ?? "").trim();
        const scope = String(args.scope ?? "global").trim();
        if (!memoryKey || !content) {
          return { outputJson: JSON.stringify({ error: "memoryKey and content required" }), logSummary: "Memory invalid", isError: true };
        }
        await supabase.from("beyond_ai_memory").upsert(
          {
            owner_user_id: verified.userId,
            memory_key: memoryKey,
            content,
            scope,
            updated_at: new Date().toISOString(),
          },
          { onConflict: "owner_user_id,memory_key" }
        );
        return {
          outputJson: JSON.stringify({ ok: true, memoryKey, scope }),
          logSummary: `Saved memory "${memoryKey}"`,
          isError: false,
        };
      }

      case "run_full_system_inspection": {
        const [cms, { count: pendingPayments }, { count: deviceTokens }, { data: meta }, { data: schedules }] =
          await Promise.all([
            listCmsBundle(supabase),
            supabase.from("beyond_bankily_payments").select("id", { count: "exact", head: true }).in("status", ["PENDING", "NEEDS_MORE_PROOF"]),
            supabase.from("beyond_device_tokens").select("id", { count: "exact", head: true }).eq("is_active", true),
            supabase.from("football_sync_meta").select("last_successful_sync_at, matches_count").eq("id", "soccer").maybeSingle(),
            supabase.from("beyond_ai_schedules").select("task_key, label, is_enabled, last_run_at"),
          ]);
        const offlineChannels = cms.channels.filter((c: any) => c.health_status === "UNAVAILABLE" || c.health_status === "HTML_PAGE").length;
        return {
          outputJson: JSON.stringify({
            channelsMasterEnabled: cms.channelsMasterEnabled,
            categoriesCount: cms.categories.length,
            managedChannelsCount: cms.channels.length,
            publishedChannelsCount: cms.channels.filter((c: any) => c.is_published).length,
            offlineManagedChannelsCount: offlineChannels,
            pendingPaymentsCount: pendingPayments ?? 0,
            activeDeviceTokensCount: deviceTokens ?? 0,
            footballMeta: meta ?? null,
            aiProvidersCount: allProviders.filter((p) => p.is_enabled).length,
            schedules: schedules ?? [],
          }),
          logSummary: "Completed full Beyond system inspection",
          isError: false,
        };
      }

      case "generate_image": {
        const prompt = String(args.prompt ?? "").trim();
        if (!prompt) {
          return { outputJson: JSON.stringify({ error: "prompt is required" }), logSummary: "Missing image prompt", isError: true };
        }
        const candidates = resolveCandidateProviders(allProviders, activeProviderId, "image_gen", "image_gen")
          .filter((p) => p.vendor !== "anthropic");
        if (candidates.length === 0) {
          return {
            outputJson: JSON.stringify({ error: "No image-capable provider configured (connect a Gemini or OpenAI key)." }),
            logSummary: "No image provider",
            isError: true,
          };
        }
        let generated: { dataUrl?: string; remoteUrl?: string; caption: string; modelUsed: string; providerName: string } | null = null;
        let lastErr: string = "Image generation failed";
        for (const cand of candidates) {
          try {
            generated = await runImageGeneration({ provider: cand, prompt });
            break;
          } catch (e) {
            lastErr = e instanceof Error ? e.message : String(e);
          }
        }
        if (!generated) {
          return { outputJson: JSON.stringify({ error: lastErr }), logSummary: "Image gen failed", isError: true };
        }
        return {
          outputJson: JSON.stringify({ ok: true, modelUsed: generated.modelUsed, caption: generated.caption }),
          logSummary: `Generated image (${generated.modelUsed})`,
          isError: false,
          generatedImage: {
            dataUrl: generated.dataUrl,
            remoteUrl: generated.remoteUrl,
            caption: generated.caption,
          },
        };
      }

      case "propose_admin_change": {
        const actionType = String(args.actionType ?? "").trim();
        const title = String(args.title ?? "Proposed Beyond Change").trim();
        const why = String(args.why ?? "").trim();
        const affectedTarget = String(args.affectedTarget ?? "").trim();
        const beforeConfig = (args.beforeConfig ?? {}) as Record<string, unknown>;
        const afterConfig = (args.afterConfig ?? {}) as Record<string, unknown>;
        const evidence = (args.evidence ?? {}) as Record<string, unknown>;
        const consequences = String(args.consequences ?? "").trim();
        const proposalHash = await computeProposalHash({
          action_type: actionType,
          affected_target: affectedTarget,
          before_config: beforeConfig,
          after_config: afterConfig,
        });

        const { data: proposal, error } = await supabase
          .from("beyond_ai_proposals")
          .insert({
            conversation_id: conversationId,
            created_by_user_id: verified.userId,
            created_by_email: verified.email,
            action_type: actionType,
            title,
            why,
            affected_target: affectedTarget,
            before_config: beforeConfig,
            after_config: afterConfig,
            evidence,
            consequences,
            proposal_hash: proposalHash,
            status: "PENDING",
          })
          .select("*")
          .single();
        if (error) throw error;

        return {
          outputJson: JSON.stringify({ ok: true, status: "PENDING_APPROVAL", proposalId: proposal.id, title }),
          logSummary: `Created proposal: ${title}`,
          isError: false,
          createdProposal: proposal,
        };
      }

      default:
        return {
          outputJson: JSON.stringify({ error: `Unknown tool: ${toolName}` }),
          logSummary: `Unknown tool: ${toolName}`,
          isError: true,
        };
    }
  } catch (err) {
    return {
      outputJson: JSON.stringify({ error: err instanceof Error ? err.message : String(err) }),
      logSummary: `${toolName} failed`,
      isError: true,
    };
  }
}

export async function executeApprovedProposal(
  supabase: SupabaseClient,
  proposal: any,
  actor: VerifiedUser,
  actorRole: string
): Promise<Record<string, unknown>> {
  const after = (proposal.after_config ?? {}) as Record<string, any>;
  const nowIso = new Date().toISOString();
  let result: Record<string, unknown> = {};

  switch (String(proposal.action_type)) {
    case "create_category":
    case "update_category": {
      const name = String(after.name ?? "").trim();
      const slug = makeSafeCategorySlug(name || "category", after.slug);
      const imageUrl = String(after.image_url ?? after.imageUrl ?? "").trim();
      const { data, error } = await supabase
        .from("beyond_channel_categories")
        .upsert(
          {
            ...(after.id ? { id: after.id } : {}),
            slug,
            name: name || slug,
            display_order: Number(after.display_order ?? after.displayOrder ?? 10) || 0,
            is_enabled: after.is_enabled !== false && after.isEnabled !== false,
            icon_name: String(after.icon_name ?? after.iconName ?? "tv"),
            ...(after.image_url !== undefined || after.imageUrl !== undefined ? { image_url: imageUrl } : {}),
            updated_at: nowIso,
          },
          { onConflict: after.id ? "id" : "slug" }
        )
        .select("*")
        .single();
      if (error) throw error;
      await bumpCmsVersion(supabase);
      result = { category: data };
      break;
    }

    case "toggle_category": {
      const catId = String(after.id ?? after.category_id ?? "");
      const enabled = after.is_enabled !== false;
      const { data, error } = await supabase
        .from("beyond_channel_categories")
        .update({ is_enabled: enabled, updated_at: nowIso })
        .eq("id", catId)
        .select("*")
        .single();
      if (error) throw error;
      await bumpCmsVersion(supabase);
      result = { category: data };
      break;
    }

    case "delete_category": {
      const catId = String(after.id ?? after.category_id ?? "");
      const { error } = await supabase.from("beyond_channel_categories").delete().eq("id", catId);
      if (error) throw error;
      await bumpCmsVersion(supabase);
      result = { deletedCategoryId: catId };
      break;
    }

    case "set_channels_master_switch": {
      const enabled = Boolean(after.channels_master_enabled ?? after.channelsMasterEnabled);
      const { error: cfgErr } = await supabase
        .from("beyond_global_config")
        .update({ channels_master_enabled: enabled, updated_at: nowIso })
        .eq("id", "default");
      if (cfgErr) throw cfgErr;
      if (!enabled && after.unpublish_all === true) {
        const { error: unpubErr } = await supabase
          .from("beyond_managed_channels")
          .update({ is_published: false, updated_at: nowIso })
          .neq("id", "00000000-0000-0000-0000-000000000000");
        if (unpubErr) throw unpubErr;
      }
      const ver = await bumpCmsVersion(supabase);
      result = { channelsMasterEnabled: enabled, cmsVersion: ver };
      break;
    }

    case "create_channel":
    case "update_channel": {
      const name = String(after.name ?? "").trim();
      const channelKey = makeSafeChannelKey(name || "channel", after.channel_key ?? after.channelKey);
      const payload: Record<string, unknown> = {
        ...(after.id ? { id: after.id } : {}),
        ...(!after.id || after.channel_key || after.channelKey ? { channel_key: channelKey } : {}),
        category_id: after.category_id ?? after.categoryId ?? null,
        name: name || channelKey,
        logo_url: String(after.logo_url ?? after.logoUrl ?? ""),
        country_code: String(after.country_code ?? after.countryCode ?? ""),
        language: String(after.language ?? ""),
        is_published: after.is_published !== false && after.isPublished !== false,
        is_enabled: after.is_enabled !== false && after.isEnabled !== false,
        sort_order: Number(after.sort_order ?? after.sortOrder ?? 0) || 0,
        updated_at: nowIso,
      };
      const chQuery = after.id
        ? supabase.from("beyond_managed_channels").update(payload).eq("id", after.id).select("*").single()
        : supabase.from("beyond_managed_channels").upsert(payload, { onConflict: "channel_key" }).select("*").single();
      const { data: ch, error } = await chQuery;
      if (error) throw error;
      if (typeof after.stream_url === "string" && after.stream_url.trim()) {
        const { error: srcErr } = await supabase.from("beyond_managed_channel_sources").insert({
          channel_id: ch.id,
          label: String(after.source_label ?? "Primary Source"),
          stream_url: after.stream_url.trim(),
          stream_type: String(after.stream_type ?? "HLS"),
          referer: String(after.referer ?? ""),
          user_agent: String(after.user_agent ?? ""),
          headers_json: after.headers_json ?? {},
          audio_url: String(after.audio_url ?? ""),
          is_enabled: true,
        });
        if (srcErr) throw srcErr;
      }
      await recordChannelVersionSnapshot(supabase, ch.id, actor.email, proposal.title);
      await bumpCmsVersion(supabase);
      result = { channel: ch };
      break;
    }

    case "toggle_channel_publish": {
      const channelId = String(after.channel_id ?? after.id ?? "");
      const { data: ch, error } = await supabase
        .from("beyond_managed_channels")
        .update({
          ...(after.is_published !== undefined ? { is_published: Boolean(after.is_published) } : {}),
          ...(after.is_enabled !== undefined ? { is_enabled: Boolean(after.is_enabled) } : {}),
          updated_at: nowIso,
        })
        .eq("id", channelId)
        .select("*")
        .single();
      if (error) throw error;
      await recordChannelVersionSnapshot(supabase, channelId, actor.email, proposal.title);
      await bumpCmsVersion(supabase);
      result = { channel: ch };
      break;
    }

    case "delete_channel": {
      const channelId = String(after.channel_id ?? after.id ?? "");
      const { error } = await supabase.from("beyond_managed_channels").delete().eq("id", channelId);
      if (error) throw error;
      await bumpCmsVersion(supabase);
      result = { deletedChannelId: channelId };
      break;
    }

    case "add_channel_source":
    case "update_channel_source": {
      const channelId = String(after.channel_id ?? after.channelId ?? "");
      const { data: src, error } = await supabase
        .from("beyond_managed_channel_sources")
        .upsert(
          {
            ...(after.id ? { id: after.id } : {}),
            channel_id: channelId,
            label: String(after.label ?? "Source"),
            stream_url: String(after.stream_url ?? after.streamUrl ?? "").trim(),
            stream_type: String(after.stream_type ?? after.streamType ?? "HLS"),
            referer: String(after.referer ?? ""),
            user_agent: String(after.user_agent ?? after.userAgent ?? ""),
            headers_json: after.headers_json ?? after.headers ?? {},
            audio_url: String(after.audio_url ?? after.audioUrl ?? ""),
            is_enabled: after.is_enabled !== false && after.isEnabled !== false,
            priority_order: Number(after.priority_order ?? after.priorityOrder ?? 0) || 0,
            updated_at: nowIso,
          },
          { onConflict: "id" }
        )
        .select("*")
        .single();
      if (error) throw error;
      await recordChannelVersionSnapshot(supabase, channelId, actor.email, proposal.title);
      await bumpCmsVersion(supabase);
      result = { source: src };
      break;
    }

    case "toggle_channel_source": {
      const sourceId = String(after.source_id ?? after.id ?? "");
      const enabled = Boolean(after.is_enabled);
      const { data: src, error } = await supabase
        .from("beyond_managed_channel_sources")
        .update({ is_enabled: enabled, updated_at: nowIso })
        .eq("id", sourceId)
        .select("*")
        .single();
      if (error) throw error;
      await recordChannelVersionSnapshot(supabase, String(src.channel_id), actor.email, proposal.title);
      await bumpCmsVersion(supabase);
      result = { source: src };
      break;
    }

    case "delete_channel_source": {
      const sourceId = String(after.source_id ?? after.id ?? "");
      const { data: existing } = await supabase.from("beyond_managed_channel_sources").select("channel_id").eq("id", sourceId).maybeSingle();
      await supabase.from("beyond_managed_channel_sources").delete().eq("id", sourceId);
      if (existing?.channel_id) {
        await recordChannelVersionSnapshot(supabase, String(existing.channel_id), actor.email, proposal.title);
      }
      await bumpCmsVersion(supabase);
      result = { deletedSourceId: sourceId };
      break;
    }

    case "rollback_channel_version": {
      const channelId = String(after.channel_id ?? "");
      const versionNumber = Number(after.version_number ?? 1);
      const { data: verRow } = await supabase
        .from("beyond_channel_config_versions")
        .select("*")
        .eq("channel_id", channelId)
        .eq("version_number", versionNumber)
        .maybeSingle();
      if (!verRow?.snapshot_json?.channel) {
        throw new Error(`Version ${versionNumber} snapshot not found`);
      }
      const snapCh = verRow.snapshot_json.channel;
      const snapSources = Array.isArray(verRow.snapshot_json.sources) ? verRow.snapshot_json.sources : [];
      await supabase
        .from("beyond_managed_channels")
        .update({
          category_id: snapCh.category_id ?? null,
          name: snapCh.name,
          logo_url: snapCh.logo_url ?? "",
          country_code: snapCh.country_code ?? "",
          language: snapCh.language ?? "",
          is_published: Boolean(snapCh.is_published),
          is_enabled: Boolean(snapCh.is_enabled),
          sort_order: Number(snapCh.sort_order ?? 0),
          updated_at: nowIso,
        })
        .eq("id", channelId);
      await supabase.from("beyond_managed_channel_sources").delete().eq("channel_id", channelId);
      if (snapSources.length > 0) {
        await supabase.from("beyond_managed_channel_sources").insert(
          snapSources.map((s: any) => ({
            channel_id: channelId,
            label: s.label ?? "Source",
            stream_url: s.stream_url,
            stream_type: s.stream_type ?? "HLS",
            referer: s.referer ?? "",
            user_agent: s.user_agent ?? "",
            headers_json: s.headers_json ?? {},
            audio_url: s.audio_url ?? "",
            is_enabled: s.is_enabled !== false,
            priority_order: Number(s.priority_order ?? 0),
          }))
        );
      }
      await recordChannelVersionSnapshot(supabase, channelId, actor.email, `Rollback to v${versionNumber}`);
      await bumpCmsVersion(supabase);
      result = { rolledBackToVersion: versionNumber };
      break;
    }

    case "manage_user_subscription": {
      const targetUserId = String(after.user_id ?? after.userId ?? "").trim();
      const op = String(after.operation ?? "GRANT").toUpperCase();
      const planKey = String(after.plan_key ?? after.planKey ?? "1_month");
      const days = Math.max(1, Math.min(3650, Number(after.days ?? 30) || 30));
      if (op === "REVOKE") {
        await supabase
          .from("beyond_user_subscriptions")
          .update({ status: "REVOKED", cancelled_at: nowIso, notes: proposal.why, updated_at: nowIso })
          .eq("user_id", targetUserId)
          .in("status", ["ACTIVE", "TRIAL"]);
      } else {
        await grantSubscriptionDuration(supabase, {
          userId: targetUserId,
          planKey,
          durationDays: days,
          source: "ADMIN_MANUAL",
          isPaidQualifying: Boolean(after.counts_as_paid),
          notes: proposal.why || "Approved via Beyond AI Admin Assistant",
        });
      }
      result = { userId: targetUserId, operation: op, days };
      break;
    }

    case "update_feature_rule": {
      const featureKey = String(after.feature_key ?? after.featureKey ?? "").trim();
      const { data, error } = await supabase
        .from("beyond_feature_permissions")
        .update({
          ...(after.access_tier ? { access_tier: String(after.access_tier) } : {}),
          ...(after.is_globally_enabled !== undefined ? { is_globally_enabled: Boolean(after.is_globally_enabled) } : {}),
          updated_at: nowIso,
        })
        .eq("feature_key", featureKey)
        .select("*")
        .single();
      if (error) throw error;
      result = { feature: data };
      break;
    }

    case "update_global_config": {
      const { data: existingCfg } = await supabase.from("beyond_global_config").select("*").eq("id", "default").maybeSingle();
      const { data, error } = await supabase
        .from("beyond_global_config")
        .upsert({ ...(existingCfg ?? {}), id: "default", ...after, updated_at: nowIso }, { onConflict: "id" })
        .select("*")
        .single();
      if (error) throw error;
      result = { globalConfig: data };
      break;
    }

    case "send_admin_notification": {
      const { data: allUsers } = await supabase.from("beyond_users").select("user_id").eq("account_status", "ACTIVE");
      const userIds = Array.from(new Set([...(allUsers ?? []).map((u: any) => String(u.user_id)), actor.userId]));
      const stats = await dispatchPushToUsers(supabase, {
        userIds,
        categoryKey: "admin_campaign",
        dedupePrefix: `ai_noti_${Date.now()}`,
        title: String(after.title ?? proposal.title),
        body: String(after.body ?? proposal.why),
        deepLinkType: String(after.deep_link_type ?? "HOME"),
        deepLinkId: String(after.deep_link_id ?? "ai"),
        bypassPreferences: true,
      });
      result = { deliveryStats: stats };
      break;
    }

    default:
      throw new Error(`Unsupported proposal action_type: ${proposal.action_type}`);
  }

  await writeAuditLog(
    supabase,
    actor,
    actorRole,
    `AI_PROPOSAL_EXECUTED:${proposal.action_type}`,
    "ai_proposal",
    String(proposal.id),
    { affectedTarget: proposal.affected_target, result }
  );

  return result;
}
