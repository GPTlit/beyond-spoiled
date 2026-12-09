import { decryptProviderSecret, safePublicFetch, validatePublicHttpUrl } from "./aiSecurity.ts";

export const UNIFIED_AI_CAPABILITIES = ["text", "vision", "tools", "image_gen", "audio", "video"];
export const UNIFIED_AI_TASK_ROLES = ["general", "reasoning", "coding", "image_gen", "vision", "audio", "video"];

export const DEFAULT_GEMINI_CHAT_MODEL = "gemini-3.5-flash-lite";
export const GEMINI_CHAT_FALLBACK_MODELS = [
  "gemini-3.5-flash-lite",
  "gemini-3.8-flash",
  "gemini-3.6-flash",
  "gemini-2.5-flash-lite",
] as const;
export const GEMINI_IMAGE_FALLBACK_MODELS = [
  "gemini-3.1-flash-image",
  "gemini-3.1-flash-lite-image",
  "gemini-3-pro-image",
] as const;

export function normalizeRawApiKey(rawKey: string): string {
  let k = String(rawKey ?? "").trim();
  // Strip accidental surrounding quotes from copy-paste
  if ((k.startsWith('"') && k.endsWith('"')) || (k.startsWith("'") && k.endsWith("'"))) {
    k = k.slice(1, -1).trim();
  }
  // Strip accidental env var prefix like GEMINI_API_KEY=AIza... or Bearer sk-...
  const envMatch = k.match(/^(?:GEMINI_API_KEY|OPENAI_API_KEY|ANTHROPIC_API_KEY|API_KEY)\s*=\s*(.+)$/i);
  if (envMatch?.[1]) {
    k = envMatch[1].trim().replace(/^["']|["']$/g, "");
  }
  if (/^Bearer\s+/i.test(k)) {
    k = k.replace(/^Bearer\s+/i, "").trim();
  }
  return k;
}

export function detectAiProviderFromKey(rawKey: string): {
  confident: boolean;
  name: string;
  vendor: string;
  baseUrl: string;
  modelId: string;
  authType: string;
  authHeaderName: string;
} {
  const k = normalizeRawApiKey(rawKey);
  if (/^AIza/i.test(k)) {
    return {
      confident: true,
      name: "Google Gemini",
      vendor: "gemini",
      baseUrl: "https://generativelanguage.googleapis.com",
      modelId: DEFAULT_GEMINI_CHAT_MODEL,
      authType: "api_key",
      authHeaderName: "x-goog-api-key",
    };
  }
  if (k.startsWith("sk-ant-")) {
    return {
      confident: true,
      name: "Anthropic Claude",
      vendor: "anthropic",
      baseUrl: "https://api.anthropic.com",
      modelId: "claude-sonnet-4-20250514",
      authType: "api_key",
      authHeaderName: "x-api-key",
    };
  }
  if (k.startsWith("gsk_")) {
    return {
      confident: true,
      name: "Groq AI",
      vendor: "openai_compatible",
      baseUrl: "https://api.groq.com/openai/v1",
      modelId: "llama-3.3-70b-versatile",
      authType: "bearer",
      authHeaderName: "Authorization",
    };
  }
  if (k.startsWith("sk-or-")) {
    return {
      confident: true,
      name: "OpenRouter AI",
      vendor: "openai_compatible",
      baseUrl: "https://openrouter.ai/api/v1",
      modelId: "openai/gpt-4o-mini",
      authType: "bearer",
      authHeaderName: "Authorization",
    };
  }
  if (k.startsWith("sk-")) {
    return {
      confident: true,
      name: "OpenAI",
      vendor: "openai",
      baseUrl: "https://api.openai.com/v1",
      modelId: "gpt-4o",
      authType: "bearer",
      authHeaderName: "Authorization",
    };
  }
  return {
    confident: false,
    name: "Google Gemini",
    vendor: "gemini",
    baseUrl: "https://generativelanguage.googleapis.com",
    modelId: DEFAULT_GEMINI_CHAT_MODEL,
    authType: "api_key",
    authHeaderName: "x-goog-api-key",
  };
}

export interface ProviderRecord {
  id: string;
  name: string;
  provider_kind: string;
  vendor: string;
  base_url: string;
  model_id: string;
  auth_type: string;
  auth_header_name: string;
  encrypted_api_key: string;
  key_last4: string;
  custom_headers_json: Record<string, string>;
  capabilities: string[];
  task_roles: string[];
  is_enabled: boolean;
  is_default: boolean;
  is_fallback: boolean;
  last_test_status: string;
  last_tested_at: string | null;
  last_test_message: string | null;
}

export interface ToolDefinition {
  name: string;
  description: string;
  parameters: Record<string, unknown>;
}

export interface ChatTurnMessage {
  role: "user" | "assistant" | "tool";
  content: string;
  images?: Array<{ mimeType: string; base64Data: string }>;
  toolCallId?: string;
  toolName?: string;
  rawToolCalls?: Array<{ id: string; name: string; args: Record<string, unknown>; thoughtSignature?: string }>;
}

export interface UnifiedModelResponse {
  text: string;
  toolCalls: Array<{ id: string; name: string; args: Record<string, unknown>; thoughtSignature?: string }>;
  modelUsed: string;
  providerName: string;
}

export function sanitizeProviderForClient(p: ProviderRecord) {
  return {
    id: p.id,
    name: p.name,
    providerKind: p.provider_kind,
    vendor: p.vendor,
    baseUrl: p.base_url,
    modelId: p.model_id,
    authType: p.auth_type,
    authHeaderName: p.auth_header_name,
    hasApiKey: Boolean(p.encrypted_api_key),
    keyLast4: p.key_last4 || "",
    customHeaders: p.custom_headers_json ?? {},
    capabilities: Array.isArray(p.capabilities) ? p.capabilities : [],
    taskRoles: Array.isArray(p.task_roles) ? p.task_roles : [],
    isEnabled: Boolean(p.is_enabled),
    isDefault: Boolean(p.is_default),
    isFallback: Boolean(p.is_fallback),
    lastTestStatus: p.last_test_status || "UNTESTED",
    lastTestedAt: p.last_tested_at,
    lastTestMessage: p.last_test_message,
  };
}

export function resolveCandidateProviders(
  providers: ProviderRecord[],
  requestedProviderId?: string | null,
  requiredCapability = "text",
  preferredTaskRole = "general"
): ProviderRecord[] {
  const enabledAi = providers.filter(
    (p) => p.is_enabled && p.provider_kind !== "CUSTOM_API_TOOL"
  );
  if (enabledAi.length === 0) return [];

  const exact = requestedProviderId
    ? enabledAi.find((p) => p.id === requestedProviderId)
    : undefined;

  const hasCap = (p: ProviderRecord) =>
    p.capabilities.length === 0 || p.capabilities.includes(requiredCapability);

  const ranked = [...enabledAi]
    .filter((p) => p.id !== exact?.id && hasCap(p))
    .sort((a, b) => {
      const aRole = a.task_roles.includes(preferredTaskRole) ? 0 : 1;
      const bRole = b.task_roles.includes(preferredTaskRole) ? 0 : 1;
      if (aRole !== bRole) return aRole - bRole;
      if (a.is_default !== b.is_default) return a.is_default ? -1 : 1;
      if (a.is_fallback !== b.is_fallback) return a.is_fallback ? -1 : 1;
      return a.name.localeCompare(b.name);
    });

  const restAnyCap = enabledAi.filter(
    (p) => p.id !== exact?.id && !ranked.some((r) => r.id === p.id)
  );
  return [...(exact ? [exact] : []), ...ranked, ...restAnyCap];
}

function defaultBaseUrlForVendor(vendor: string): string {
  switch (vendor.toLowerCase()) {
    case "gemini":
      return "https://generativelanguage.googleapis.com";
    case "openai":
      return "https://api.openai.com/v1";
    case "anthropic":
      return "https://api.anthropic.com";
    default:
      return "";
  }
}

function buildAuthHeaders(
  provider: ProviderRecord,
  secret: string
): Record<string, string> {
  const headers: Record<string, string> = {
    Accept: "application/json",
    ...(provider.custom_headers_json ?? {}),
  };
  if (secret) {
    const authType = (provider.auth_type || "bearer").toLowerCase();
    const headerName = (provider.auth_header_name || "Authorization").trim();
    if (authType === "bearer") {
      headers[headerName] = `Bearer ${secret}`;
    } else if (authType === "custom_header") {
      headers[headerName] = secret;
    } else if (authType === "api_key") {
      headers[headerName || "x-api-key"] = secret;
    }
  }
  return headers;
}

function normalizeBaseUrlForVendor(vendor: string, rawBaseUrl: string): string {
  let clean = (rawBaseUrl || defaultBaseUrlForVendor(vendor)).trim().replace(/\/+$/, "");
  if (vendor === "gemini") {
    if (!clean || !clean.includes("googleapis.com")) {
      clean = "https://generativelanguage.googleapis.com";
    }
    clean = clean.replace(/\/v1(?:beta)?$/i, "");
  }
  return clean;
}

export function isDeprecatedGeminiModel(modelId: string): boolean {
  const m = modelId.trim().toLowerCase().replace(/^models\//, "");
  return (
    m === "gemini-2.5-flash" ||
    m === "gemini-2.5-flash-preview" ||
    m === "gemini-2.0-flash" ||
    m === "gemini-2.0-flash-exp" ||
    m === "gemini-3.5-flash" ||
    /^gemini-1\./.test(m)
  );
}

function isModelMismatchedForVendor(vendor: string, modelId: string): boolean {
  const m = modelId.trim().toLowerCase();
  if (!m) return true;
  if (vendor === "gemini") {
    return /^(gpt-|o1|o3|o4|claude-|llama-|dall-e|chatgpt)/.test(m) || isDeprecatedGeminiModel(m);
  }
  if (vendor === "openai") return /^(gemini-|claude-|imagen-)/.test(m);
  if (vendor === "anthropic") return /^(gemini-|gpt-|o1|o3|o4|dall-e|imagen-)/.test(m);
  return false;
}

function isBaseUrlMismatchedForVendor(vendor: string, baseUrl: string): boolean {
  const u = baseUrl.trim().toLowerCase();
  if (!u) return true;
  if (vendor === "gemini") return !u.includes("googleapis.com") || /\/v1(?:beta)?$/i.test(u);
  if (vendor === "openai") return u.includes("googleapis.com") || u.includes("anthropic.com");
  if (vendor === "anthropic") return !u.includes("anthropic.com");
  return false;
}

async function readJsonSafely(response: Response): Promise<{ json: any; rawText: string }> {
  const rawText = await response.text();
  if (!rawText || !rawText.trim()) {
    return { json: null, rawText: "" };
  }
  try {
    return { json: JSON.parse(rawText), rawText };
  } catch {
    return { json: null, rawText };
  }
}

export function resolveEffectiveAiConnection(provider: ProviderRecord, rawSecret: string): {
  secret: string;
  vendor: string;
  baseUrl: string;
  modelId: string;
  authType: string;
  authHeaderName: string;
  healedFromDetected: boolean;
  detectedName: string;
} {
  const secret = normalizeRawApiKey(rawSecret);
  let vendor = (provider.vendor || "gemini").toLowerCase();
  let baseUrl = (provider.base_url || defaultBaseUrlForVendor(vendor)).trim().replace(/\/+$/, "");
  let modelId = (provider.model_id || "").trim();
  let authType = (provider.auth_type || "bearer").toLowerCase();
  let authHeaderName = (provider.auth_header_name || "Authorization").trim();
  let healedFromDetected = false;
  let detectedName = provider.name;

  if (provider.provider_kind !== "CUSTOM_API_TOOL" && secret) {
    const detected = detectAiProviderFromKey(secret);
    if (detected.confident) {
      if (detected.vendor !== vendor) {
        vendor = detected.vendor;
        baseUrl = detected.baseUrl;
        modelId = detected.modelId;
        authType = detected.authType;
        authHeaderName = detected.authHeaderName;
        detectedName = detected.name;
        healedFromDetected = true;
      } else {
        if (isBaseUrlMismatchedForVendor(vendor, baseUrl)) {
          baseUrl = normalizeBaseUrlForVendor(vendor, detected.baseUrl);
          healedFromDetected = true;
        }
        if (isModelMismatchedForVendor(vendor, modelId)) {
          modelId = detected.modelId;
          healedFromDetected = true;
        }
        if (authType !== detected.authType || authHeaderName !== detected.authHeaderName) {
          authType = detected.authType;
          authHeaderName = detected.authHeaderName;
          healedFromDetected = true;
        }
      }
    }
  }

  if (provider.provider_kind !== "CUSTOM_API_TOOL") {
    const normalizedBase = normalizeBaseUrlForVendor(vendor, baseUrl);
    if (normalizedBase !== baseUrl) {
      baseUrl = normalizedBase;
      healedFromDetected = true;
    }
    if (isModelMismatchedForVendor(vendor, modelId)) {
      modelId = vendor === "gemini"
        ? DEFAULT_GEMINI_CHAT_MODEL
        : vendor === "anthropic"
        ? "claude-sonnet-4-20250514"
        : "gpt-4o";
      healedFromDetected = true;
    }
  }

  return { secret, vendor, baseUrl, modelId, authType, authHeaderName, healedFromDetected, detectedName };
}

function extractSuggestedGeminiModel(errText: string): string | null {
  const match = errText.match(/models\/([a-z0-9][a-z0-9._-]+)/i);
  return match?.[1] ? match[1].trim() : null;
}

function isGeminiModelUnavailableError(status: number, errMessage: string): boolean {
  if (status === 404 || status === 410) return true;
  const lower = errMessage.toLowerCase();
  return (
    (status === 400 || status === 403 || status === 429) &&
    (lower.includes("no longer available") ||
      lower.includes("not found") ||
      lower.includes("deprecated") ||
      lower.includes("please update your code") ||
      lower.includes("not supported for generatecontent"))
  );
}

export async function testProviderConnection(
  provider: ProviderRecord
): Promise<{ ok: boolean; status: string; message: string; resolvedModelId?: string }> {
  const rawSecret = await decryptProviderSecret(provider.encrypted_api_key);
  const { secret, vendor, baseUrl, modelId } = resolveEffectiveAiConnection(provider, rawSecret);

  if (!baseUrl) {
    return { ok: false, status: "FAILED", message: "Endpoint / base URL is required" };
  }
  const urlCheck = validatePublicHttpUrl(baseUrl);
  if (!urlCheck.ok) {
    return { ok: false, status: "FAILED", message: urlCheck.reason };
  }

  try {
    if (vendor === "gemini") {
      if (!secret) return { ok: false, status: "FAILED", message: "Gemini API key is required" };
      const initialModel = (modelId || DEFAULT_GEMINI_CHAT_MODEL).trim().replace(/^models\//, "");
      const tryProbeGemini = async (targetModel: string) => {
        const probeUrl = `${baseUrl}/v1beta/models/${encodeURIComponent(targetModel)}:generateContent?key=${encodeURIComponent(secret)}`;
        const { response } = await safePublicFetch(
          probeUrl,
          {
            method: "POST",
            headers: { "Content-Type": "application/json", ...(provider.custom_headers_json ?? {}) },
            body: JSON.stringify({
              contents: [{ role: "user", parts: [{ text: "OK" }] }],
              generationConfig: { maxOutputTokens: 4 },
            }),
          },
          10_000
        );
        const { json, rawText } = await readJsonSafely(response);
        const errMsg = String(json?.error?.message || rawText.slice(0, 260) || "");
        return { response, errMsg, targetModel };
      };

      const tried = new Set<string>();
      let firstFailure = { status: 0, errMsg: "" };
      const queue = [initialModel, ...GEMINI_CHAT_FALLBACK_MODELS];

      while (queue.length > 0) {
        const candidate = queue.shift()!;
        if (!candidate || tried.has(candidate)) continue;
        tried.add(candidate);

        const res = await tryProbeGemini(candidate);
        if (res.response.ok) {
          return {
            ok: true,
            status: "OK",
            message: `Connected to Gemini (${candidate})`,
            resolvedModelId: candidate,
          };
        }
        if (!firstFailure.status) {
          firstFailure = { status: res.response.status, errMsg: res.errMsg };
        }
        const suggested = extractSuggestedGeminiModel(res.errMsg);
        if (suggested && !tried.has(suggested)) {
          queue.unshift(suggested);
        }
        if (!isGeminiModelUnavailableError(res.response.status, res.errMsg)) {
          return {
            ok: false,
            status: "FAILED",
            message: `HTTP ${res.response.status}: ${res.errMsg || "Gemini request failed"}`,
          };
        }
      }

      // Final fallback: list available models and probe first supported generateContent flash model
      const listUrl = `${baseUrl}/v1beta/models?key=${encodeURIComponent(secret)}`;
      const { response: listResp } = await safePublicFetch(listUrl, { method: "GET" }, 10_000);
      const { json: listJson, rawText: listRaw } = await readJsonSafely(listResp);
      if (listResp.ok) {
        const modelsList: any[] = Array.isArray(listJson?.models) ? listJson.models : [];
        const supported = modelsList
          .filter((m) =>
            Array.isArray(m?.supportedGenerationMethods) &&
            m.supportedGenerationMethods.includes("generateContent")
          )
          .map((m) => String(m?.name ?? "").replace(/^models\//, ""))
          .filter((n) => n && !tried.has(n));
        const candidateList = [
          ...supported.filter((n) => n.includes("flash-lite") || n.includes("flash")),
          ...supported.filter((n) => !n.includes("flash")),
        ].slice(0, 4);
        for (const candidate of candidateList) {
          const res = await tryProbeGemini(candidate);
          if (res.response.ok) {
            return {
              ok: true,
              status: "OK",
              message: `Connected to Gemini (${candidate})`,
              resolvedModelId: candidate,
            };
          }
        }
      } else {
        const listErrMsg = listJson?.error?.message || listRaw.slice(0, 220) || "Empty response";
        return { ok: false, status: "FAILED", message: `HTTP ${listResp.status}: ${listErrMsg}` };
      }

      return {
        ok: false,
        status: "FAILED",
        message: `HTTP ${firstFailure.status || 404}: ${firstFailure.errMsg || "No compatible Gemini model responded"}`,
      };
    }

    if (vendor === "anthropic") {
      if (!secret) return { ok: false, status: "FAILED", message: "Anthropic API key is required" };
      const model = (provider.model_id || "claude-sonnet-4-20250514").trim();
      const { response } = await safePublicFetch(
        `${baseUrl}/v1/messages`,
        {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            "x-api-key": secret,
            "anthropic-version": "2023-06-01",
            ...(provider.custom_headers_json ?? {}),
          },
          body: JSON.stringify({
            model,
            max_tokens: 8,
            messages: [{ role: "user", content: "Reply with OK" }],
          }),
        },
        12_000
      );
      const raw = await response.text();
      if (!response.ok) {
        return { ok: false, status: "FAILED", message: `HTTP ${response.status}: ${raw.slice(0, 220)}` };
      }
      return { ok: true, status: "OK", message: `Connected to Anthropic (${model})` };
    }

    if (vendor === "custom_http" || provider.provider_kind === "CUSTOM_API_TOOL") {
      const headers = buildAuthHeaders(provider, secret);
      const { response } = await safePublicFetch(baseUrl, { method: "GET", headers }, 10_000);
      await response.body?.cancel();
      if (response.status >= 500) {
        return { ok: false, status: "FAILED", message: `HTTP ${response.status} server error` };
      }
      return { ok: true, status: "OK", message: `Custom API reachable (HTTP ${response.status})` };
    }

    // OpenAI / OpenAI-compatible
    const headers = buildAuthHeaders(provider, secret);
    const modelsUrl = baseUrl.endsWith("/models") ? baseUrl : `${baseUrl}/models`;
    const { response } = await safePublicFetch(modelsUrl, { method: "GET", headers }, 10_000);
    if (response.ok) {
      await response.body?.cancel();
      const modelNote = provider.model_id ? ` · ${provider.model_id}` : "";
      return { ok: true, status: "OK", message: `Connected (HTTP ${response.status}${modelNote})` };
    }
    const errText = await response.text();
    return { ok: false, status: "FAILED", message: `HTTP ${response.status}: ${errText.slice(0, 220)}` };
  } catch (err) {
    return {
      ok: false,
      status: "FAILED",
      message: err instanceof Error ? err.message : String(err),
    };
  }
}

export async function runProviderChatTurn(params: {
  provider: ProviderRecord;
  systemPrompt: string;
  messages: ChatTurnMessage[];
  tools: ToolDefinition[];
}): Promise<UnifiedModelResponse> {
  const { provider, systemPrompt, messages, tools } = params;
  const rawSecret = await decryptProviderSecret(provider.encrypted_api_key);
  const effective = resolveEffectiveAiConnection(provider, rawSecret);
  const vendor = effective.vendor;
  const baseUrl = effective.baseUrl;
  const secret = effective.secret;
  const effectiveProvider: ProviderRecord = effective.healedFromDetected
    ? {
        ...provider,
        vendor: effective.vendor,
        base_url: effective.baseUrl,
        model_id: effective.modelId,
        auth_type: effective.authType,
        auth_header_name: effective.authHeaderName,
      }
    : provider;
  const modelId = (effective.modelId || (vendor === "gemini" ? DEFAULT_GEMINI_CHAT_MODEL : vendor === "anthropic" ? "claude-sonnet-4-20250514" : "gpt-4o-mini")).trim();

  if (vendor === "gemini") {
    const contents: any[] = [];
    for (const m of messages) {
      if (m.role === "user") {
        const parts: any[] = [];
        if (m.content) parts.push({ text: m.content });
        for (const img of m.images ?? []) {
          parts.push({
            inlineData: { mimeType: img.mimeType || "image/jpeg", data: img.base64Data },
          });
        }
        contents.push({ role: "user", parts });
      } else if (m.role === "assistant") {
        const parts: any[] = [];
        if (m.content) parts.push({ text: m.content });
        for (const tc of m.rawToolCalls ?? []) {
          const partObj: Record<string, unknown> = { functionCall: { name: tc.name, args: tc.args } };
          if (tc.thoughtSignature) {
            partObj.thoughtSignature = tc.thoughtSignature;
          }
          parts.push(partObj);
        }
        if (parts.length > 0) contents.push({ role: "model", parts });
      } else if (m.role === "tool") {
        let parsedResp: unknown = { result: m.content };
        try {
          parsedResp = JSON.parse(m.content);
        } catch {
          parsedResp = { result: m.content };
        }
        contents.push({
          role: "function",
          parts: [
            {
              functionResponse: {
                name: m.toolName || "tool",
                response: typeof parsedResp === "object" && parsedResp !== null ? parsedResp : { value: parsedResp },
              },
            },
          ],
        });
      }
    }

    const payload: Record<string, unknown> = {
      systemInstruction: { parts: [{ text: systemPrompt }] },
      contents,
      generationConfig: { temperature: 0.4, maxOutputTokens: 4096 },
    };
    if (tools.length > 0) {
      payload.tools = [
        {
          functionDeclarations: tools.map((t) => ({
            name: t.name,
            description: t.description,
            parameters: t.parameters,
          })),
        },
      ];
    }

    const cleanModelId = modelId.replace(/^models\//, "");
    const invokeGeminiChat = async (targetModel: string) => {
      const url = `${baseUrl}/v1beta/models/${encodeURIComponent(targetModel)}:generateContent?key=${encodeURIComponent(secret)}`;
      const { response } = await safePublicFetch(
        url,
        {
          method: "POST",
          headers: { "Content-Type": "application/json", ...(provider.custom_headers_json ?? {}) },
          body: JSON.stringify(payload),
        },
        45_000
      );
      const { json, rawText } = await readJsonSafely(response);
      return { response, json, rawText, targetModel };
    };

    const triedModels = new Set<string>();
    const modelQueue = [cleanModelId, ...GEMINI_CHAT_FALLBACK_MODELS];
    let res = await invokeGeminiChat(modelQueue.shift()!);
    triedModels.add(res.targetModel);

    while (!res.response.ok) {
      const errMsg = String(res.json?.error?.message || res.rawText || "");
      const suggested = extractSuggestedGeminiModel(errMsg);
      if (suggested && !triedModels.has(suggested)) {
        modelQueue.unshift(suggested);
      }
      if (!isGeminiModelUnavailableError(res.response.status, errMsg)) {
        break;
      }
      const nextModel = modelQueue.find((m) => m && !triedModels.has(m));
      if (!nextModel) break;
      triedModels.add(nextModel);
      res = await invokeGeminiChat(nextModel);
    }

    if (!res.response.ok) {
      throw new Error(
        res.json?.error?.message ||
          (res.rawText ? `Gemini HTTP ${res.response.status}: ${res.rawText.slice(0, 220)}` : `Gemini HTTP ${res.response.status}`)
      );
    }
    if (!res.json) {
      throw new Error(`Gemini returned a non-JSON response (HTTP ${res.response.status})`);
    }
    const json = res.json;
    const candidateParts = json?.candidates?.[0]?.content?.parts ?? [];
    const textChunks: string[] = [];
    const toolCalls: Array<{ id: string; name: string; args: Record<string, unknown>; thoughtSignature?: string }> = [];
    for (let i = 0; i < candidateParts.length; i++) {
      const part = candidateParts[i];
      if (typeof part?.text === "string" && part.text && !part?.thought) {
        textChunks.push(part.text);
      }
      if (part?.functionCall?.name) {
        toolCalls.push({
          id: `gem_${Date.now()}_${i}`,
          name: String(part.functionCall.name),
          args: (part.functionCall.args ?? {}) as Record<string, unknown>,
          thoughtSignature: typeof part?.thoughtSignature === "string" ? part.thoughtSignature : undefined,
        });
      }
    }
    return {
      text: textChunks.join("\n").trim(),
      toolCalls,
      modelUsed: res.targetModel,
      providerName: provider.name,
    };
  }

  if (vendor === "anthropic") {
    const apiMessages: any[] = [];
    for (const m of messages) {
      if (m.role === "user") {
        const contentBlocks: any[] = [];
        for (const img of m.images ?? []) {
          contentBlocks.push({
            type: "image",
            source: { type: "base64", media_type: img.mimeType || "image/jpeg", data: img.base64Data },
          });
        }
        contentBlocks.push({ type: "text", text: m.content || "(empty)" });
        apiMessages.push({ role: "user", content: contentBlocks });
      } else if (m.role === "assistant") {
        const blocks: any[] = [];
        if (m.content) blocks.push({ type: "text", text: m.content });
        for (const tc of m.rawToolCalls ?? []) {
          blocks.push({ type: "tool_use", id: tc.id, name: tc.name, input: tc.args });
        }
        apiMessages.push({ role: "assistant", content: blocks });
      } else if (m.role === "tool") {
        apiMessages.push({
          role: "user",
          content: [{ type: "tool_result", tool_use_id: m.toolCallId || "tool_0", content: m.content }],
        });
      }
    }

    const payload: Record<string, unknown> = {
      model: modelId,
      max_tokens: 4096,
      system: systemPrompt,
      messages: apiMessages,
    };
    if (tools.length > 0) {
      payload.tools = tools.map((t) => ({
        name: t.name,
        description: t.description,
        input_schema: t.parameters,
      }));
    }

    const { response } = await safePublicFetch(
      `${baseUrl}/v1/messages`,
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "x-api-key": secret,
          "anthropic-version": "2023-06-01",
          ...(provider.custom_headers_json ?? {}),
        },
        body: JSON.stringify(payload),
      },
      45_000
    );
    const { json, rawText } = await readJsonSafely(response);
    if (!response.ok) {
      throw new Error(json?.error?.message || (rawText ? `Anthropic HTTP ${response.status}: ${rawText.slice(0, 220)}` : `Anthropic HTTP ${response.status}`));
    }
    if (!json) {
      throw new Error(`Anthropic returned a non-JSON response (HTTP ${response.status})`);
    }
    const blocks = Array.isArray(json?.content) ? json.content : [];
    const textChunks: string[] = [];
    const toolCalls: Array<{ id: string; name: string; args: Record<string, unknown> }> = [];
    for (const blk of blocks) {
      if (blk?.type === "text" && blk.text) textChunks.push(String(blk.text));
      if (blk?.type === "tool_use" && blk.name) {
        toolCalls.push({
          id: String(blk.id || `ant_${Date.now()}`),
          name: String(blk.name),
          args: (blk.input ?? {}) as Record<string, unknown>,
        });
      }
    }
    return {
      text: textChunks.join("\n").trim(),
      toolCalls,
      modelUsed: modelId,
      providerName: provider.name,
    };
  }

  // OpenAI & OpenAI-Compatible
  const openAiMessages: any[] = [{ role: "system", content: systemPrompt }];
  for (const m of messages) {
    if (m.role === "user") {
      if (m.images && m.images.length > 0) {
        const parts: any[] = [{ type: "text", text: m.content || "Inspect attached image" }];
        for (const img of m.images) {
          parts.push({
            type: "image_url",
            image_url: { url: `data:${img.mimeType || "image/jpeg"};base64,${img.base64Data}` },
          });
        }
        openAiMessages.push({ role: "user", content: parts });
      } else {
        openAiMessages.push({ role: "user", content: m.content });
      }
    } else if (m.role === "assistant") {
      const msg: Record<string, unknown> = { role: "assistant", content: m.content || null };
      if (m.rawToolCalls && m.rawToolCalls.length > 0) {
        msg.tool_calls = m.rawToolCalls.map((tc) => ({
          id: tc.id,
          type: "function",
          function: { name: tc.name, arguments: JSON.stringify(tc.args) },
        }));
      }
      openAiMessages.push(msg);
    } else if (m.role === "tool") {
      openAiMessages.push({
        role: "tool",
        tool_call_id: m.toolCallId || "tool_0",
        content: m.content,
      });
    }
  }

  const chatUrl = baseUrl.endsWith("/chat/completions") ? baseUrl : `${baseUrl}/chat/completions`;
  const headers = {
    "Content-Type": "application/json",
    ...buildAuthHeaders(effectiveProvider, secret),
  };
  const payload: Record<string, unknown> = {
    model: modelId,
    messages: openAiMessages,
    temperature: 0.4,
  };
  if (tools.length > 0) {
    payload.tools = tools.map((t) => ({
      type: "function",
      function: { name: t.name, description: t.description, parameters: t.parameters },
    }));
    payload.tool_choice = "auto";
  }

  const { response } = await safePublicFetch(
    chatUrl,
    { method: "POST", headers, body: JSON.stringify(payload) },
    45_000
  );
  const { json, rawText } = await readJsonSafely(response);
  if (!response.ok) {
    throw new Error(json?.error?.message || (rawText ? `Provider HTTP ${response.status}: ${rawText.slice(0, 220)}` : `Provider HTTP ${response.status}`));
  }
  if (!json) {
    throw new Error(`Provider returned a non-JSON response (HTTP ${response.status})`);
  }
  const choiceMsg = json?.choices?.[0]?.message ?? {};
  const rawCalls = Array.isArray(choiceMsg?.tool_calls) ? choiceMsg.tool_calls : [];
  const toolCalls = rawCalls.map((tc: any, idx: number) => {
    let args: Record<string, unknown> = {};
    try {
      args = typeof tc?.function?.arguments === "string"
        ? JSON.parse(tc.function.arguments)
        : (tc?.function?.arguments ?? {});
    } catch {
      args = {};
    }
    return {
      id: String(tc?.id || `oai_${Date.now()}_${idx}`),
      name: String(tc?.function?.name ?? ""),
      args,
    };
  }).filter((t: any) => Boolean(t.name));

  return {
    text: String(choiceMsg?.content ?? "").trim(),
    toolCalls,
    modelUsed: String(json?.model ?? modelId),
    providerName: provider.name,
  };
}

function resolveImageModelForVendor(vendor: string, configuredModelId: string): string {
  const clean = configuredModelId.trim();
  if (vendor === "gemini") {
    if (clean.includes("imagen") || (clean.includes("-image") && !clean.includes("2.0-flash-exp"))) {
      return clean;
    }
    return GEMINI_IMAGE_FALLBACK_MODELS[0];
  }
  if (clean.includes("image") || clean.includes("dall-e") || clean.includes("flux")) {
    return clean;
  }
  return "gpt-image-1";
}

export async function runImageGeneration(params: {
  provider: ProviderRecord;
  prompt: string;
}): Promise<{ dataUrl?: string; remoteUrl?: string; caption: string; modelUsed: string; providerName: string }> {
  const { provider, prompt } = params;
  const rawSecret = await decryptProviderSecret(provider.encrypted_api_key);
  const effective = resolveEffectiveAiConnection(provider, rawSecret);
  const vendor = effective.vendor;
  if (vendor === "anthropic") {
    throw new Error("Anthropic Claude does not offer an image generation endpoint. Add a Gemini or OpenAI API key to generate images alongside Claude.");
  }
  const baseUrl = effective.baseUrl;
  const secret = effective.secret;
  const effectiveProvider: ProviderRecord = effective.healedFromDetected
    ? {
        ...provider,
        vendor: effective.vendor,
        base_url: effective.baseUrl,
        model_id: effective.modelId,
        auth_type: effective.authType,
        auth_header_name: effective.authHeaderName,
      }
    : provider;
  const modelId = resolveImageModelForVendor(vendor, effective.modelId || "");

  if (vendor === "gemini") {
    if (modelId.includes("imagen")) {
      const url = `${baseUrl}/v1beta/models/${encodeURIComponent(modelId)}:predict?key=${encodeURIComponent(secret)}`;
      const { response } = await safePublicFetch(
        url,
        {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            instances: [{ prompt }],
            parameters: { sampleCount: 1 },
          }),
        },
        45_000
      );
      const { json, rawText } = await readJsonSafely(response);
      if (!response.ok) throw new Error(json?.error?.message || (rawText ? `Imagen HTTP ${response.status}: ${rawText.slice(0, 220)}` : `Imagen HTTP ${response.status}`));
      const b64 = json?.predictions?.[0]?.bytesBase64Encoded;
      if (!b64) throw new Error("No image returned from Imagen");
      return {
        dataUrl: `data:image/png;base64,${b64}`,
        caption: prompt,
        modelUsed: modelId,
        providerName: provider.name,
      };
    } else {
      const invokeGeminiImage = async (targetModel: string) => {
        const url = `${baseUrl}/v1beta/models/${encodeURIComponent(targetModel)}:generateContent?key=${encodeURIComponent(secret)}`;
        const { response } = await safePublicFetch(
          url,
          {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
              contents: [{ parts: [{ text: prompt }] }],
              generationConfig: { responseModalities: ["TEXT", "IMAGE"] },
            }),
          },
          45_000
        );
        const { json, rawText } = await readJsonSafely(response);
        return { response, json, rawText, targetModel };
      };

      const tried = new Set<string>();
      const queue = [modelId, ...GEMINI_IMAGE_FALLBACK_MODELS];
      let attempt = await invokeGeminiImage(queue.shift()!);
      tried.add(attempt.targetModel);

      while (!attempt.response.ok) {
        const errMsg = String(attempt.json?.error?.message || attempt.rawText || "");
        const suggested = extractSuggestedGeminiModel(errMsg);
        if (suggested && !tried.has(suggested)) queue.unshift(suggested);
        if (!isGeminiModelUnavailableError(attempt.response.status, errMsg)) break;
        const nextModel = queue.find((m) => m && !tried.has(m));
        if (!nextModel) break;
        tried.add(nextModel);
        attempt = await invokeGeminiImage(nextModel);
      }

      if (!attempt.response.ok) {
        throw new Error(
          attempt.json?.error?.message ||
            (attempt.rawText ? `Gemini Image HTTP ${attempt.response.status}: ${attempt.rawText.slice(0, 220)}` : `Gemini Image HTTP ${attempt.response.status}`)
        );
      }
      const parts = attempt.json?.candidates?.[0]?.content?.parts ?? [];
      let dataUrl: string | undefined;
      let text = "";
      for (const part of parts) {
        if (part?.inlineData?.data) {
          const mime = part.inlineData.mimeType || "image/png";
          dataUrl = `data:${mime};base64,${part.inlineData.data}`;
        }
        if (part?.text) text = String(part.text);
      }
      if (!dataUrl) throw new Error("Provider did not return an image. Check that the selected model supports image output.");
      return {
        dataUrl,
        caption: text || prompt,
        modelUsed: attempt.targetModel,
        providerName: provider.name,
      };
    }
  }

  // OpenAI / compatible images API (automatically fallback from gpt-image-1 to dall-e-3 if org unverified)
  const imgUrl = baseUrl.endsWith("/images/generations") ? baseUrl : `${baseUrl}/images/generations`;
  const headers = { "Content-Type": "application/json", ...buildAuthHeaders(effectiveProvider, secret) };
  const attemptGenerate = async (targetModel: string) => {
    const { response } = await safePublicFetch(
      imgUrl,
      {
        method: "POST",
        headers,
        body: JSON.stringify({
          model: targetModel,
          prompt,
          n: 1,
          size: "1024x1024",
        }),
      },
      45_000
    );
    const { json, rawText } = await readJsonSafely(response);
    return { response, json, rawText, targetModel };
  };

  let attempt = await attemptGenerate(modelId);
  if (!attempt.response.ok && modelId === "gpt-image-1") {
    attempt = await attemptGenerate("dall-e-3");
  }
  if (!attempt.response.ok) {
    throw new Error(
      attempt.json?.error?.message ||
        (attempt.rawText ? `Image API HTTP ${attempt.response.status}: ${attempt.rawText.slice(0, 220)}` : `Image API HTTP ${attempt.response.status}`)
    );
  }
  const item = attempt.json?.data?.[0];
  const b64 = item?.b64_json;
  const remote = item?.url;
  if (!b64 && !remote) throw new Error("No image payload returned");
  return {
    dataUrl: b64 ? `data:image/png;base64,${b64}` : undefined,
    remoteUrl: remote ? String(remote) : undefined,
    caption: String(item?.revised_prompt ?? prompt),
    modelUsed: attempt.targetModel,
    providerName: provider.name,
  };
}

export async function executeCustomApiTool(
  provider: ProviderRecord,
  pathOrUrl: string,
  method = "GET",
  bodyPayload?: unknown
): Promise<{ status: number; bodyText: string; url: string }> {
  const secret = await decryptProviderSecret(provider.encrypted_api_key);
  const headers = buildAuthHeaders(provider, secret);
  const base = (provider.base_url || "").replace(/\/+$/, "");
  const cleanTarget = pathOrUrl.trim();
  const targetUrl = /^https?:\/\//i.test(cleanTarget)
    ? cleanTarget
    : `${base}${cleanTarget.startsWith("/") ? "" : "/"}${cleanTarget}`;

  const cleanMethod = method.toUpperCase() === "POST" ? "POST" : "GET";
  if (cleanMethod === "POST") {
    headers["Content-Type"] = "application/json";
  }

  const { response, finalUrl } = await safePublicFetch(
    targetUrl,
    {
      method: cleanMethod,
      headers,
      body: cleanMethod === "POST" && bodyPayload !== undefined ? JSON.stringify(bodyPayload) : undefined,
    },
    12_000
  );
  const text = await response.text();
  return {
    status: response.status,
    bodyText: text.slice(0, 8000),
    url: finalUrl,
  };
}
