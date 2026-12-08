import { createClient, SupabaseClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";
import { jsonResponse } from "./auth.ts";

export const OWNER_EMAIL = "salemmoustapha15@gmail.com";
export const OWNER_EMAILS = ["salemmoustapha15@gmail.com", "salemmoustapha18@gmail.com"] as const;
export function isOwnerEmail(email: string | null | undefined): boolean {
  const clean = (email ?? "").trim().toLowerCase();
  return (OWNER_EMAILS as readonly string[]).includes(clean);
}
export const DEFAULT_FIREBASE_PROJECT_ID = "gen-lang-client-0415818693";
export const ALLOWED_FIREBASE_PROJECT_IDS = [
  "gen-lang-client-0415818693",
  "gen-lang-client-0438011383",
] as const;

export interface VerifiedUser {
  userId: string;
  email: string;
  emailVerified: boolean;
  displayName: string;
  avatarUrl: string | null;
}

export interface AdminAccessContext {
  isAdmin: boolean;
  isOwner: boolean;
  roleName: string;
  permissions: Record<string, boolean>;
}

const ALL_PERMISSION_KEYS = [
  "overview",
  "users",
  "subscriptions",
  "plans",
  "payments",
  "referrals",
  "codes",
  "features",
  "notifications",
  "global_config",
  "app_versions",
  "roles",
  "audit_logs",
  "ai_assistant",
  "channels_cms",
] as const;

export function createServiceSupabase(): SupabaseClient {
  return createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
    { auth: { persistSession: false } }
  );
}

let cachedJwks: { keys: JsonWebKey[]; expiresAtMs: number } | null = null;

async function fetchFirebaseJwks(): Promise<JsonWebKey[]> {
  const now = Date.now();
  if (cachedJwks && cachedJwks.expiresAtMs > now) {
    return cachedJwks.keys;
  }
  const resp = await fetch(
    "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com"
  );
  if (!resp.ok) {
    throw new Error("Unable to fetch Firebase public keys");
  }
  const body = await resp.json();
  const keys = Array.isArray(body?.keys) ? (body.keys as JsonWebKey[]) : [];
  cachedJwks = { keys, expiresAtMs: now + 30 * 60_000 };
  return keys;
}

function base64UrlDecode(input: string): Uint8Array {
  const pad = input.length % 4 === 0 ? "" : "=".repeat(4 - (input.length % 4));
  const b64 = (input + pad).replace(/-/g, "+").replace(/_/g, "/");
  const bin = atob(b64);
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) {
    bytes[i] = bin.charCodeAt(i);
  }
  return bytes;
}

function decodeJwtPart(part: string): any {
  const text = new TextDecoder().decode(base64UrlDecode(part));
  return JSON.parse(text);
}

async function verifyFirebaseJwtCryptographically(token: string): Promise<VerifiedUser | null> {
  const parts = token.split(".");
  if (parts.length !== 3) return null;

  const header = decodeJwtPart(parts[0]);
  const payload = decodeJwtPart(parts[1]);
  const signatureBytes = base64UrlDecode(parts[2]);

  if (header?.alg !== "RS256" || !header?.kid) return null;

  const envProjectId = (Deno.env.get("FIREBASE_PROJECT_ID") ?? "").trim();
  const allowedProjectIds = envProjectId
    ? [envProjectId, ...ALLOWED_FIREBASE_PROJECT_IDS]
    : [...ALLOWED_FIREBASE_PROJECT_IDS];
  const nowSec = Math.floor(Date.now() / 1000);
  if (typeof payload?.exp !== "number" || payload.exp <= nowSec - 60) return null;
  if (typeof payload?.iat !== "number" || payload.iat > nowSec + 300) return null;
  const tokenAud = String(payload?.aud ?? "").trim();
  if (!allowedProjectIds.includes(tokenAud)) return null;
  if (payload?.iss !== `https://securetoken.google.com/${tokenAud}`) return null;

  const jwks = await fetchFirebaseJwks();
  const jwk = jwks.find((k: any) => k.kid === header.kid);
  if (!jwk) return null;

  const key = await crypto.subtle.importKey(
    "jwk",
    jwk,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["verify"]
  );
  const signingInput = new TextEncoder().encode(`${parts[0]}.${parts[1]}`);
  const valid = await crypto.subtle.verify("RSASSA-PKCS1-v1_5", key, signatureBytes, signingInput);
  if (!valid) return null;

  const sub = String(payload?.sub ?? payload?.user_id ?? "").trim();
  const email = String(payload?.email ?? "").trim().toLowerCase();
  if (!sub || !email) return null;

  return {
    userId: sub,
    email,
    emailVerified: Boolean(payload?.email_verified),
    displayName: String(payload?.name ?? email.split("@")[0] ?? "Beyond Member"),
    avatarUrl: typeof payload?.picture === "string" ? payload.picture : null,
  };
}

async function verifyGoogleIdTokenFallback(token: string): Promise<VerifiedUser | null> {
  const resp = await fetch(`https://oauth2.googleapis.com/tokeninfo?id_token=${encodeURIComponent(token)}`);
  if (!resp.ok) return null;
  const info = await resp.json();
  const aud = String(info?.aud ?? "");
  const envPrefix = (Deno.env.get("GOOGLE_CLIENT_ID_PREFIX") ?? "").trim();
  const allowedPrefixes = envPrefix
    ? [envPrefix, "605840041543-", "349628823022-"]
    : ["605840041543-", "349628823022-"];
  if (!allowedPrefixes.some((p) => aud.startsWith(p))) return null;
  if (String(info?.email_verified) !== "true") return null;

  const sub = String(info?.sub ?? "").trim();
  const email = String(info?.email ?? "").trim().toLowerCase();
  if (!sub || !email) return null;

  return {
    userId: sub,
    email,
    emailVerified: true,
    displayName: String(info?.name ?? email.split("@")[0] ?? "Beyond Member"),
    avatarUrl: typeof info?.picture === "string" ? info.picture : null,
  };
}

export async function authenticateRequest(req: Request): Promise<VerifiedUser | null> {
  const customHeader = (req.headers.get("x-beyond-user-token") ?? "").trim();
  const authHeader = (req.headers.get("authorization") ?? "").trim();
  const bearer = authHeader.toLowerCase().startsWith("bearer ") ? authHeader.slice(7).trim() : "";

  const candidateToken = customHeader || bearer;
  if (!candidateToken || candidateToken.split(".").length !== 3) {
    return null;
  }

  try {
    const firebaseUser = await verifyFirebaseJwtCryptographically(candidateToken);
    if (firebaseUser) return firebaseUser;
  } catch {
    // Fallback below
  }

  try {
    return await verifyGoogleIdTokenFallback(candidateToken);
  } catch {
    return null;
  }
}

export function generateCryptoCode(prefix: string, segments = 3, segLen = 4): string {
  const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  const bytes = new Uint8Array(segments * segLen);
  crypto.getRandomValues(bytes);
  const parts: string[] = [];
  let idx = 0;
  for (let s = 0; s < segments; s++) {
    let seg = "";
    for (let j = 0; j < segLen; j++) {
      seg += alphabet[bytes[idx++] % alphabet.length];
    }
    parts.push(seg);
  }
  return `${prefix}-${parts.join("-")}`;
}

async function allocateUniqueReferralCode(
  supabase: SupabaseClient,
  excludeUserId?: string
): Promise<string> {
  for (let attempt = 0; attempt < 8; attempt++) {
    const candidate = generateCryptoCode("BYD", 1, 7).replace("BYD-", "BYD");
    const { data: clash } = await supabase
      .from("beyond_users")
      .select("user_id")
      .eq("referral_code", candidate)
      .maybeSingle();
    if (!clash || (excludeUserId && String(clash.user_id) === excludeUserId)) {
      return candidate;
    }
  }
  const fallbackSuffix = crypto.randomUUID().replace(/-/g, "").slice(0, 8).toUpperCase();
  return `BYD${fallbackSuffix}`;
}

export async function ensureBeyondUserRecord(
  supabase: SupabaseClient,
  verified: VerifiedUser,
  meta?: { countryCode?: string; timezone?: string; handle?: string }
): Promise<any> {
  const { data: existing } = await supabase
    .from("beyond_users")
    .select("*")
    .eq("user_id", verified.userId)
    .maybeSingle();

  const nowIso = new Date().toISOString();
  if (!existing) {
    let inserted: any = null;
    let lastError: unknown = null;
    for (let attempt = 0; attempt < 5; attempt++) {
      const referralCode = await allocateUniqueReferralCode(supabase, verified.userId);
      const row = {
        user_id: verified.userId,
        email: verified.email,
        display_name: verified.displayName,
        handle: meta?.handle ?? null,
        avatar_url: verified.avatarUrl,
        country_code: (meta?.countryCode || "US").toUpperCase(),
        timezone: meta?.timezone || "UTC",
        referral_code: referralCode,
        last_active_at: nowIso,
        updated_at: nowIso,
      };
      const { data, error } = await supabase
        .from("beyond_users")
        .insert(row)
        .select("*")
        .single();
      if (!error) {
        inserted = data;
        break;
      }
      lastError = error;
      if (String((error as any)?.code ?? "") !== "23505") {
        throw error;
      }
    }
    if (!inserted) throw lastError ?? new Error("Unable to allocate unique referral code");

    await supabase.from("beyond_notification_preferences").upsert({
      user_id: verified.userId,
      timezone: meta?.timezone || "UTC",
      updated_at: nowIso,
    }, { onConflict: "user_id" });

    return inserted;
  }

  const updateFields: Record<string, unknown> = {
    email: verified.email,
    last_active_at: nowIso,
    updated_at: nowIso,
  };
  if (verified.displayName) updateFields.display_name = verified.displayName;
  if (verified.avatarUrl) updateFields.avatar_url = verified.avatarUrl;
  if (meta?.countryCode) updateFields.country_code = meta.countryCode.toUpperCase();
  if (meta?.timezone) updateFields.timezone = meta.timezone;
  if (meta?.handle) updateFields.handle = meta.handle;

  const existingCode = String(existing.referral_code ?? "").trim().toUpperCase();
  let needsNewCode = !existingCode || existingCode === "NULL" || existingCode === "BEYOND";
  if (!needsNewCode) {
    const { data: sameCodeUsers } = await supabase
      .from("beyond_users")
      .select("user_id")
      .eq("referral_code", existingCode)
      .neq("user_id", verified.userId)
      .limit(1);
    if (sameCodeUsers && sameCodeUsers.length > 0) {
      needsNewCode = true;
    }
  }
  if (needsNewCode) {
    updateFields.referral_code = await allocateUniqueReferralCode(supabase, verified.userId);
  }

  const { data: updated } = await supabase
    .from("beyond_users")
    .update(updateFields)
    .eq("user_id", verified.userId)
    .select("*")
    .single();

  if (meta?.timezone) {
    await supabase
      .from("beyond_notification_preferences")
      .upsert({ user_id: verified.userId, timezone: meta.timezone, updated_at: nowIso }, { onConflict: "user_id" });
  }

  return updated ?? existing;
}

export async function resolveAdminAccess(
  supabase: SupabaseClient,
  verified: VerifiedUser
): Promise<AdminAccessContext> {
  const emailLower = verified.email.toLowerCase();
  if (isOwnerEmail(emailLower) && verified.emailVerified) {
    const fullPerms: Record<string, boolean> = {};
    for (const k of ALL_PERMISSION_KEYS) fullPerms[k] = true;
    await supabase.from("beyond_admin_roles").upsert({
      email: emailLower,
      user_id: verified.userId,
      role_name: "OWNER",
      permissions: fullPerms,
      is_active: true,
      updated_at: new Date().toISOString(),
    }, { onConflict: "email" });

    return {
      isAdmin: true,
      isOwner: true,
      roleName: "OWNER",
      permissions: fullPerms,
    };
  }

  const { data: roleRow } = await supabase
    .from("beyond_admin_roles")
    .select("*")
    .eq("is_active", true)
    .or(`user_id.eq.${verified.userId},email.eq.${emailLower}`)
    .maybeSingle();

  if (!roleRow) {
    return {
      isAdmin: false,
      isOwner: false,
      roleName: "USER",
      permissions: {},
    };
  }

  // Staff NEVER receive automatic Owner role escalation via client/DB row mismatch
  const perms = (roleRow.permissions ?? {}) as Record<string, boolean>;
  const hasAnyPerm = Object.values(perms).some((v) => v === true);
  if (!hasAnyPerm) {
    return {
      isAdmin: false,
      isOwner: false,
      roleName: "USER",
      permissions: {},
    };
  }

  return {
    isAdmin: true,
    isOwner: false,
    roleName: String(roleRow.role_name),
    permissions: perms,
  };
}

export function hasAdminPermission(access: AdminAccessContext, permKey: string): boolean {
  if (!access.isAdmin) return false;
  if (access.isOwner) return true;
  if (permKey === "roles" || permKey === "global_config") {
    return Boolean(access.permissions[permKey]);
  }
  return Boolean(access.permissions[permKey]);
}

export function unauthorizedResponse(msg = "Authentication required") {
  return jsonResponse({ error: msg }, 401);
}

export function forbiddenResponse(msg = "Permission denied") {
  return jsonResponse({ error: msg }, 403);
}

export async function writeAuditLog(
  supabase: SupabaseClient,
  actor: VerifiedUser | { userId: string; email: string },
  actorRole: string,
  action: string,
  targetType: string | null,
  targetId: string | null,
  details: Record<string, unknown> = {}
) {
  await supabase.from("beyond_audit_logs").insert({
    actor_user_id: actor.userId,
    actor_email: actor.email,
    actor_role: actorRole,
    action,
    target_type: targetType,
    target_id: targetId,
    details,
  });
}
