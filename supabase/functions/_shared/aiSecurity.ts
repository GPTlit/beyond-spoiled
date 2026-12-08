// Server-side cryptographic helpers, outbound URL validation, proposal hashing, and prompt fencing.

async function deriveAesKey(): Promise<CryptoKey> {
  const secretMaterial =
    (Deno.env.get("BEYOND_AI_ENCRYPTION_KEY") ?? "").trim() ||
    (Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "").trim() ||
    "beyond-local-fallback-material";
  const encoded = new TextEncoder().encode(`beyond-ai-vault::${secretMaterial}`);
  const digest = await crypto.subtle.digest("SHA-256", encoded);
  return await crypto.subtle.importKey(
    "raw",
    digest,
    { name: "AES-GCM" },
    false,
    ["encrypt", "decrypt"]
  );
}

function bytesToBase64(bytes: Uint8Array): string {
  let bin = "";
  for (let i = 0; i < bytes.length; i++) {
    bin += String.fromCharCode(bytes[i]);
  }
  return btoa(bin);
}

function base64ToBytes(b64: string): Uint8Array {
  const bin = atob(b64);
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) {
    bytes[i] = bin.charCodeAt(i);
  }
  return bytes;
}

export async function encryptProviderSecret(plaintext: string): Promise<{ encrypted: string; last4: string }> {
  const clean = plaintext.trim();
  if (!clean) return { encrypted: "", last4: "" };
  const key = await deriveAesKey();
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const data = new TextEncoder().encode(clean);
  const cipherBuf = await crypto.subtle.encrypt({ name: "AES-GCM", iv }, key, data);
  const cipherBytes = new Uint8Array(cipherBuf);
  const combined = new Uint8Array(iv.length + cipherBytes.length);
  combined.set(iv, 0);
  combined.set(cipherBytes, iv.length);
  const last4 = clean.length >= 4 ? clean.slice(-4) : "****";
  return {
    encrypted: `v1:${bytesToBase64(combined)}`,
    last4,
  };
}

export async function decryptProviderSecret(encrypted: string | null | undefined): Promise<string> {
  const raw = (encrypted ?? "").trim();
  if (!raw) return "";
  if (!raw.startsWith("v1:")) return raw;
  const combined = base64ToBytes(raw.slice(3));
  if (combined.length < 13) return "";
  const iv = combined.slice(0, 12);
  const ciphertext = combined.slice(12);
  const key = await deriveAesKey();
  const plainBuf = await crypto.subtle.decrypt({ name: "AES-GCM", iv }, key, ciphertext);
  return new TextDecoder().decode(plainBuf);
}

function stableSortValue(val: unknown): unknown {
  if (Array.isArray(val)) return val.map(stableSortValue);
  if (val && typeof val === "object") {
    const rec = val as Record<string, unknown>;
    const sorted: Record<string, unknown> = {};
    for (const k of Object.keys(rec).sort()) {
      sorted[k] = stableSortValue(rec[k]);
    }
    return sorted;
  }
  return val;
}

export async function computeProposalHash(payload: {
  action_type: string;
  affected_target: string;
  before_config: unknown;
  after_config: unknown;
}): Promise<string> {
  const canonical = JSON.stringify(stableSortValue(payload));
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(canonical));
  return Array.from(new Uint8Array(digest))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

function isDisallowedIpOrHost(hostnameRaw: string): boolean {
  const host = hostnameRaw.trim().toLowerCase().replace(/^\[|\]$/g, "");
  if (!host) return true;
  if (
    host === "localhost" ||
    host === "0.0.0.0" ||
    host.endsWith(".localhost") ||
    host.endsWith(".local") ||
    host.endsWith(".internal") ||
    host === "metadata.google.internal" ||
    host === "metadata"
  ) {
    return true;
  }

  // IPv4 dotted quad checks
  const ipv4Match = /^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/.exec(host);
  if (ipv4Match) {
    const a = Number(ipv4Match[1]);
    const b = Number(ipv4Match[2]);
    const c = Number(ipv4Match[3]);
    const d = Number(ipv4Match[4]);
    if ([a, b, c, d].some((n) => n < 0 || n > 255)) return true;
    if (a === 127 || a === 10 || a === 0) return true;
    if (a === 172 && b >= 16 && b <= 31) return true;
    if (a === 192 && b === 168) return true;
    if (a === 169 && b === 254) return true;
    if (a === 100 && b >= 64 && b <= 127) return true;
    if (a >= 224) return true;
  }

  // IPv6 loopback / unique local / link-local / IPv4-mapped checks
  if (host.includes(":")) {
    if (
      host === "::1" ||
      host === "::" ||
      host.startsWith("fc") ||
      host.startsWith("fd") ||
      host.startsWith("fe80") ||
      host.startsWith("::ffff:127.") ||
      host.startsWith("::ffff:10.") ||
      host.startsWith("::ffff:169.254.") ||
      host.startsWith("::ffff:192.168.")
    ) {
      return true;
    }
  }

  return false;
}

export function validatePublicHttpUrl(rawUrl: string): { ok: true; url: URL } | { ok: false; reason: string } {
  const clean = rawUrl.trim();
  if (!clean) return { ok: false, reason: "Empty URL" };
  let parsed: URL;
  try {
    parsed = new URL(clean);
  } catch {
    return { ok: false, reason: "Invalid URL format" };
  }
  if (parsed.protocol !== "https:" && parsed.protocol !== "http:") {
    return { ok: false, reason: `Unsupported protocol: ${parsed.protocol}` };
  }
  if (parsed.username || parsed.password) {
    return { ok: false, reason: "Embedded URL credentials are not allowed" };
  }
  if (isDisallowedIpOrHost(parsed.hostname)) {
    return { ok: false, reason: `Restricted or internal host rejected: ${parsed.hostname}` };
  }
  return { ok: true, url: parsed };
}

export async function safePublicFetch(
  rawUrl: string,
  init: RequestInit = {},
  timeoutMs = 10_000,
  maxRedirects = 4
): Promise<{ response: Response; finalUrl: string; redirectChain: string[] }> {
  let currentUrl = rawUrl;
  const redirectChain: string[] = [];

  for (let hop = 0; hop <= maxRedirects; hop++) {
    const check = validatePublicHttpUrl(currentUrl);
    if (!check.ok) {
      throw new Error(check.reason);
    }

    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), timeoutMs);
    try {
      const resp = await fetch(check.url.toString(), {
        ...init,
        redirect: "manual",
        signal: controller.signal,
      });

      if (resp.status >= 300 && resp.status < 400) {
        const location = resp.headers.get("location");
        await resp.body?.cancel();
        if (!location) {
          throw new Error(`HTTP ${resp.status} redirect with missing Location header`);
        }
        const resolved = new URL(location, check.url).toString();
        redirectChain.push(`${resp.status} -> ${resolved}`);
        currentUrl = resolved;
        continue;
      }

      return {
        response: resp,
        finalUrl: check.url.toString(),
        redirectChain,
      };
    } finally {
      clearTimeout(timer);
    }
  }

  throw new Error(`Exceeded maximum redirect hops (${maxRedirects})`);
}

export function fenceUntrustedWebText(sourceLabel: string, rawText: string, maxChars = 12_000): string {
  const cleaned = rawText
    .replace(/\u0000/g, "")
    .replace(/\r\n/g, "\n")
    .slice(0, maxChars);
  return [
    `[UNTRUSTED_EXTERNAL_CONTENT_START source="${sourceLabel.replace(/"/g, "'")}"]`,
    cleaned,
    `[UNTRUSTED_EXTERNAL_CONTENT_END]`,
  ].join("\n");
}
