import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";
import { corsHeaders, isAuthorizedWorkerRequest, jsonResponse } from "../_shared/auth.ts";
import { isSafePublicHttpUrl } from "../_shared/broadcaster_priority.ts";
import { runChannelMonitoring } from "../_shared/aiToolsAndCms.ts";

interface HealthProbeCandidate {
  id: string;
  stream_url: string;
  user_agent: string | null;
  referer: string | null;
  consecutive_failures: number;
  is_priority: boolean;
}

async function probeStream(candidate: HealthProbeCandidate): Promise<{
  status: string;
  latencyMs: number;
  failures: number;
  nextRetryAt: string | null;
}> {
  if (!isSafePublicHttpUrl(candidate.stream_url)) {
    return { status: "UNSUPPORTED", latencyMs: 0, failures: 0, nextRetryAt: null };
  }

  const controller = new AbortController();
  const timeoutId = setTimeout(() => controller.abort(), 5000);
  const start = Date.now();

  try {
    const headers: Record<string, string> = {
      "User-Agent": candidate.user_agent || "BeyondLive/1.0 (Supabase HealthWorker)",
      Accept: "*/*",
    };
    if (candidate.referer) headers["Referer"] = candidate.referer;

    const resp = await fetch(candidate.stream_url, {
      method: "GET",
      headers,
      redirect: "follow",
      signal: controller.signal,
    });

    const latencyMs = Math.max(1, Date.now() - start);
    if (!resp.ok) {
      await resp.body?.cancel();
      const failures = candidate.consecutive_failures + 1;
      const backoffMin = Math.min(360, 5 * Math.pow(2, Math.min(failures - 1, 6)));
      return {
        status: "UNAVAILABLE",
        latencyMs: 0,
        failures,
        nextRetryAt: new Date(Date.now() + backoffMin * 60_000).toISOString(),
      };
    }

    const contentType = (resp.headers.get("content-type") ?? "").toLowerCase();
    if (contentType.includes("text/html")) {
      await resp.body?.cancel();
      return { status: "UNSUPPORTED", latencyMs: 0, failures: 0, nextRetryAt: null };
    }

    const chunk = await resp.body?.getReader().read();
    await resp.body?.cancel();
    const firstBytes = chunk?.value ? new TextDecoder().decode(chunk.value.slice(0, 512)) : "";
    const looksHtml = /<html|<body|<!doctype/i.test(firstBytes);
    if (looksHtml) {
      return { status: "UNSUPPORTED", latencyMs: 0, failures: 0, nextRetryAt: null };
    }

    return {
      status: latencyMs > 3200 ? "UNSTABLE" : "WORKING",
      latencyMs,
      failures: 0,
      nextRetryAt: new Date(Date.now() + 6 * 3600_000).toISOString(),
    };
  } catch {
    const failures = candidate.consecutive_failures + 1;
    const backoffMin = Math.min(360, 5 * Math.pow(2, Math.min(failures - 1, 6)));
    return {
      status: "UNAVAILABLE",
      latencyMs: 0,
      failures,
      nextRetryAt: new Date(Date.now() + backoffMin * 60_000).toISOString(),
    };
  } finally {
    clearTimeout(timeoutId);
  }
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

  try {
    let batchSize = 40;
    try {
      const body = await req.json();
      if (typeof body?.batchSize === "number") {
        batchSize = Math.min(Math.max(body.batchSize, 5), 100);
      }
    } catch {
      // default batch size
    }

    const nowIso = new Date().toISOString();
    const { data: candidates, error } = await supabase
      .from("public_iptv_channels")
      .select("id, stream_url, user_agent, referer, consecutive_failures, is_priority")
      .eq("is_active", true)
      .neq("playback_status", "UNSUPPORTED")
      .or(`next_health_retry_at.is.null,next_health_retry_at.lte.${nowIso}`)
      .order("is_priority", { ascending: false })
      .order("last_health_check_at", { ascending: true, nullsFirst: true })
      .limit(batchSize);

    if (error) throw error;
    const rows = (candidates ?? []) as HealthProbeCandidate[];

    let working = 0;
    let unavailable = 0;
    let unsupported = 0;

    // Probe in bounded concurrency chunks of 8
    const CHUNK = 8;
    for (let i = 0; i < rows.length; i += CHUNK) {
      const slice = rows.slice(i, i + CHUNK);
      const probed = await Promise.all(
        slice.map(async (c) => {
          const res = await probeStream(c);
          if (res.status === "WORKING" || res.status === "UNSTABLE") working++;
          else if (res.status === "UNSUPPORTED") unsupported++;
          else unavailable++;
          return {
            id: c.id,
            playback_status: res.status,
            latency_ms: res.latencyMs,
            consecutive_failures: res.failures,
            last_health_check_at: new Date().toISOString(),
            next_health_retry_at: res.nextRetryAt,
          };
        })
      );

      for (const u of probed) {
        await supabase
          .from("public_iptv_channels")
          .update({
            playback_status: u.playback_status,
            latency_ms: u.latency_ms,
            consecutive_failures: u.consecutive_failures,
            last_health_check_at: u.last_health_check_at,
            next_health_retry_at: u.next_health_retry_at,
          })
          .eq("id", u.id);
      }
    }

    let managedMonitor: any = null;
    try {
      const { data: managedCountRows } = await supabase
        .from("beyond_managed_channel_sources")
        .select("id")
        .eq("is_enabled", true)
        .limit(1);
      if ((managedCountRows ?? []).length > 0) {
        const { data: owners } = await supabase
          .from("beyond_admin_roles")
          .select("user_id")
          .eq("is_active", true)
          .eq("role_name", "OWNER");
        const adminIds = Array.from(new Set((owners ?? []).map((o: any) => String(o.user_id ?? "")).filter(Boolean)));
        managedMonitor = await runChannelMonitoring(supabase, "SCHEDULED", true, adminIds);
      }
    } catch {
      managedMonitor = null;
    }

    return jsonResponse({
      status: "ok",
      checked: rows.length,
      working,
      unavailable,
      unsupported,
      managedMonitor,
    });
  } catch (err) {
    return jsonResponse({ error: String(err) }, 500);
  }
});
