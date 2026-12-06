export const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type, x-cron-secret, x-beyond-user-token, x-webhook-signature",
  "Access-Control-Allow-Methods": "POST, GET, OPTIONS",
};

function constantTimeEquals(a: string, b: string): boolean {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

export function isAuthorizedWorkerRequest(req: Request): boolean {
  const serviceKey = (Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "").trim();
  const cronSecret = (Deno.env.get("CRON_SECRET") ?? "").trim();

  const authHeader = (req.headers.get("authorization") ?? "").trim();
  const bearerToken = authHeader.toLowerCase().startsWith("bearer ")
    ? authHeader.slice(7).trim()
    : "";
  const cronHeader = (req.headers.get("x-cron-secret") ?? "").trim();

  if (serviceKey && bearerToken && constantTimeEquals(bearerToken, serviceKey)) {
    return true;
  }
  if (cronSecret && cronHeader && constantTimeEquals(cronHeader, cronSecret)) {
    return true;
  }
  if (cronSecret && bearerToken && constantTimeEquals(bearerToken, cronSecret)) {
    return true;
  }
  return false;
}

export function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      ...corsHeaders,
      "Content-Type": "application/json",
    },
  });
}
