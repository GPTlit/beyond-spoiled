import { decryptProviderSecret, safePublicFetch, validatePublicHttpUrl } from "./aiSecurity.ts";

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
  rawToolCalls?: Array<{ id: string; name: string; args: Record<string, unknown> }>;
}

export interface UnifiedModelResponse {
  text: string;
  toolCalls: Array<{ id: string; name: string; args: Record<string, unknown> }>;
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

export async function testProviderConnection(
  provider: ProviderRecord
): Promise<{ ok: boolean; status: string; message: string }> {
  const vendor = (provider.vendor || "openai_compatible").toLowerCase();
  const baseUrl = (provider.base_url || defaultBaseUrlForVendor(vendor)).replace(/\/+$/, "");
  const secret = await decryptProviderSecret(provider.encrypted_api_key);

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
      const model = (provider.model_id || "gemini-2.5-flash").trim().replace(/^models\//, "");
      const testUrl = `${baseUrl}/v1beta/models/${encodeURIComponent(model)}?key=${encodeURIComponent(secret)}`;
      const { response } = await safePublicFetch(testUrl, { method: "GET" }, 10_000);
      const raw = await response.text();
      if (!response.ok) {
        return { ok: false, status: "FAILED", message: `HTTP ${response.status}: ${raw.slice(0, 220)}` };
      }
      return { ok: true, status: "OK", message: `Connected to Gemini (${model})` };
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
  const vendor = (provider.vendor || "openai_compatible").toLowerCase();
  const baseUrl = (provider.base_url || defaultBaseUrlForVendor(vendor)).replace(/\/+$/, "");
  const secret = await decryptProviderSecret(provider.encrypted_api_key);
  const modelId = (provider.model_id || (vendor === "gemini" ? "gemini-2.5-flash" : vendor === "anthropic" ? "claude-sonnet-4-20250514" : "gpt-4o-mini")).trim();

  if (vendor === "gemini") {
    const url = `${baseUrl}/v1beta/models/${encodeURIComponent(modelId)}:generateContent?key=${encodeURIComponent(secret)}`;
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
          parts.push({ functionCall: { name: tc.name, args: tc.args } });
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

    const { response } = await safePublicFetch(
      url,
      {
        method: "POST",
        headers: { "Content-Type": "application/json", ...(provider.custom_headers_json ?? {}) },
        body: JSON.stringify(payload),
      },
      45_000
    );
    const json = await response.json();
    if (!response.ok) {
      throw new Error(json?.error?.message || `Gemini HTTP ${response.status}`);
    }
    const candidateParts = json?.candidates?.[0]?.content?.parts ?? [];
    const textChunks: string[] = [];
    const toolCalls: Array<{ id: string; name: string; args: Record<string, unknown> }> = [];
    for (let i = 0; i < candidateParts.length; i++) {
      const part = candidateParts[i];
      if (typeof part?.text === "string" && part.text) {
        textChunks.push(part.text);
      }
      if (part?.functionCall?.name) {
        toolCalls.push({
          id: `gem_${Date.now()}_${i}`,
          name: String(part.functionCall.name),
          args: (part.functionCall.args ?? {}) as Record<string, unknown>,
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
    const json = await response.json();
    if (!response.ok) {
      throw new Error(json?.error?.message || `Anthropic HTTP ${response.status}`);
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
    ...buildAuthHeaders(provider, secret),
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
  const json = await response.json();
  if (!response.ok) {
    throw new Error(json?.error?.message || `Provider HTTP ${response.status}`);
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

export async function runImageGeneration(params: {
  provider: ProviderRecord;
  prompt: string;
}): Promise<{ dataUrl?: string; remoteUrl?: string; caption: string; modelUsed: string; providerName: string }> {
  const { provider, prompt } = params;
  const vendor = (provider.vendor || "openai").toLowerCase();
  const baseUrl = (provider.base_url || defaultBaseUrlForVendor(vendor)).replace(/\/+$/, "");
  const secret = await decryptProviderSecret(provider.encrypted_api_key);
  const modelId = (provider.model_id || (vendor === "gemini" ? "gemini-2.0-flash-exp-image-generation" : "gpt-image-1")).trim();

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
      const json = await response.json();
      if (!response.ok) throw new Error(json?.error?.message || `Imagen HTTP ${response.status}`);
      const b64 = json?.predictions?.[0]?.bytesBase64Encoded;
      if (!b64) throw new Error("No image returned from Imagen");
      return {
        dataUrl: `data:image/png;base64,${b64}`,
        caption: prompt,
        modelUsed: modelId,
        providerName: provider.name,
      };
    } else {
      const url = `${baseUrl}/v1beta/models/${encodeURIComponent(modelId)}:generateContent?key=${encodeURIComponent(secret)}`;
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
      const json = await response.json();
      if (!response.ok) throw new Error(json?.error?.message || `Gemini Image HTTP ${response.status}`);
      const parts = json?.candidates?.[0]?.content?.parts ?? [];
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
        modelUsed: modelId,
        providerName: provider.name,
      };
    }
  }

  // OpenAI / compatible images API
  const imgUrl = baseUrl.endsWith("/images/generations") ? baseUrl : `${baseUrl}/images/generations`;
  const headers = { "Content-Type": "application/json", ...buildAuthHeaders(provider, secret) };
  const { response } = await safePublicFetch(
    imgUrl,
    {
      method: "POST",
      headers,
      body: JSON.stringify({
        model: modelId,
        prompt,
        n: 1,
        size: "1024x1024",
      }),
    },
    45_000
  );
  const json = await response.json();
  if (!response.ok) throw new Error(json?.error?.message || `Image API HTTP ${response.status}`);
  const item = json?.data?.[0];
  const b64 = item?.b64_json;
  const remote = item?.url;
  if (!b64 && !remote) throw new Error("No image payload returned");
  return {
    dataUrl: b64 ? `data:image/png;base64,${b64}` : undefined,
    remoteUrl: remote ? String(remote) : undefined,
    caption: String(item?.revised_prompt ?? prompt),
    modelUsed: modelId,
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
