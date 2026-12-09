import { corsHeaders, jsonResponse } from "../_shared/auth.ts";
import {
  authenticateRequest,
  createServiceSupabase,
  ensureBeyondUserRecord,
  forbiddenResponse,
  generateCryptoCode,
  resolveAdminAccess,
  unauthorizedResponse,
  writeAuditLog,
} from "../_shared/beyondAuth.ts";
import {
  computeUserEntitlements,
  dispatchPushToUsers,
  processQualifyingPurchaseReferral,
} from "../_shared/beyondBusiness.ts";

function extractErrorMessage(err: unknown): string {
  if (typeof err === "string") {
    const clean = err.trim();
    return clean && clean !== "[object Object]" ? clean : "Request failed";
  }
  if (err instanceof Error) return err.message || "Request failed";
  if (err && typeof err === "object") {
    const rec = err as Record<string, unknown>;
    const msg = rec.message ?? rec.error ?? rec.details ?? rec.hint;
    if (typeof msg === "string" && msg.trim() && msg.trim() !== "[object Object]") {
      return msg.trim();
    }
    try {
      const json = JSON.stringify(err);
      if (json && json !== "{}") return json;
    } catch {
      // ignore
    }
  }
  return "Unexpected client API error";
}

function decodeValidatedImageBase64(dataUrlOrB64: string): { bytes: Uint8Array; ext: string; mime: string } | null {
  let clean = dataUrlOrB64.trim();
  let declaredMime = "";
  if (clean.startsWith("data:")) {
    const commaIdx = clean.indexOf(",");
    if (commaIdx < 0) return null;
    const header = clean.slice(5, commaIdx).toLowerCase();
    declaredMime = header.split(";")[0];
    clean = clean.slice(commaIdx + 1);
  }
  const binStr = atob(clean);
  if (binStr.length < 32 || binStr.length > 5 * 1024 * 1024) return null;
  const bytes = new Uint8Array(binStr.length);
  for (let i = 0; i < binStr.length; i++) bytes[i] = binStr.charCodeAt(i);

  // Magic byte verification (never trust extension alone)
  const isJpeg = bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff;
  const isPng = bytes[0] === 0x89 && bytes[1] === 0x50 && bytes[2] === 0x4e && bytes[3] === 0x47;
  const isWebp =
    bytes[0] === 0x52 && bytes[1] === 0x49 && bytes[2] === 0x46 && bytes[3] === 0x46 &&
    bytes[8] === 0x57 && bytes[9] === 0x45 && bytes[10] === 0x42 && bytes[11] === 0x50;

  if (isJpeg) return { bytes, ext: "jpg", mime: "image/jpeg" };
  if (isPng) return { bytes, ext: "png", mime: "image/png" };
  if (isWebp) return { bytes, ext: "webp", mime: "image/webp" };
  if (declaredMime === "image/jpeg") return { bytes, ext: "jpg", mime: "image/jpeg" };
  return null;
}

async function trySendWhatsAppOwnerNotification(text: string): Promise<boolean> {
  const token = (Deno.env.get("WHATSAPP_ACCESS_TOKEN") ?? "").trim();
  const phoneId = (Deno.env.get("WHATSAPP_PHONE_NUMBER_ID") ?? "").trim();
  const ownerPhone = (Deno.env.get("WHATSAPP_OWNER_PHONE") ?? "").replace(/[^0-9]/g, "");
  if (!token || !phoneId || !ownerPhone) return false;

  try {
    const resp = await fetch(`https://graph.facebook.com/v20.0/${phoneId}/messages`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${token}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        messaging_product: "whatsapp",
        to: ownerPhone,
        type: "text",
        text: { body: text.slice(0, 1000) },
      }),
    });
    return resp.ok;
  } catch {
    return false;
  }
}

async function fetchPublishedChannelsBundle(supabase: any, globalConfig: any) {
  try {
    const [{ data: categories, error: catErr }, { data: channels, error: chErr }, { data: sources, error: srcErr }] = await Promise.all([
      supabase
        .from("beyond_channel_categories")
        .select("id,name,slug,icon_name,image_url,display_order,is_enabled")
        .order("display_order")
        .order("name"),
      supabase
        .from("beyond_managed_channels")
        .select("id,channel_key,category_id,name,logo_url,country_code,language,sort_order,health_status,is_enabled,is_published")
        .order("sort_order")
        .order("name"),
      supabase
        .from("beyond_managed_channel_sources")
        .select("id,channel_id,label,stream_url,stream_type,referer,user_agent,headers_json,audio_url,priority_order,health_status")
        .eq("is_enabled", true)
        .order("priority_order")
        .order("created_at"),
    ]);

    if (catErr || chErr || srcErr) {
      throw catErr || chErr || srcErr;
    }

    const enabledCategories = (categories ?? []).filter((c: any) => c.is_enabled !== false);
    const enabledCategoryIds = new Set(enabledCategories.map((c: any) => String(c.id)));
    const categoryNameMap = new Map<string, string>();
    for (const c of enabledCategories) {
      categoryNameMap.set(String(c.id), String(c.name ?? "Live"));
    }

    const sourcesByChannel = new Map<string, any[]>();
    for (const s of sources ?? []) {
      const chId = String(s.channel_id ?? "");
      if (!chId) continue;
      const list = sourcesByChannel.get(chId) ?? [];
      list.push(s);
      sourcesByChannel.set(chId, list);
    }

    const suppressedChannelKeys: string[] = [];
    const suppressedChannelNames: string[] = [];

    const publishedChannels = (channels ?? [])
      .filter((ch: any) => {
        const chSources = sourcesByChannel.get(String(ch.id)) ?? [];
        const categoryBlocked = Boolean(ch.category_id && !enabledCategoryIds.has(String(ch.category_id)));
        const isAllowed = ch.is_enabled !== false && ch.is_published === true && !categoryBlocked && chSources.length > 0;
        if (!isAllowed) {
          const ck = String(ch.channel_key ?? "").trim();
          const nm = String(ch.name ?? "").trim();
          if (ck) suppressedChannelKeys.push(ck);
          if (nm) suppressedChannelNames.push(nm);
        }
        return isAllowed;
      })
      .map((ch: any) => ({
        ...ch,
        slug: String(ch.channel_key ?? ""),
        category_name:
          (ch.category_id ? categoryNameMap.get(String(ch.category_id)) : null) ??
          "Live",
        sources: sourcesByChannel.get(String(ch.id)) ?? [],
      }));

    return {
      channelsMasterEnabled: globalConfig?.channels_master_enabled !== false,
      channelsCmsVersion: Number(globalConfig?.channels_cms_version ?? 1) || 1,
      channelCategories: enabledCategories,
      publishedChannels,
      suppressedChannelKeys,
      suppressedChannelNames,
    };
  } catch {
    return {
      channelsMasterEnabled: globalConfig?.channels_master_enabled !== false,
      channelsCmsVersion: Number(globalConfig?.channels_cms_version ?? 1) || 1,
      channelCategories: [],
      publishedChannels: [],
      suppressedChannelKeys: [],
      suppressedChannelNames: [],
    };
  }
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });

  const supabase = createServiceSupabase();
  let body: any = {};
  try {
    if (req.method === "POST") {
      body = await req.json();
    }
  } catch {
    body = {};
  }

  const action = String(body?.action ?? "get_bootstrap").trim();

  const detectedHeaderCountry = (
    req.headers.get("cf-ipcountry") ??
    req.headers.get("x-vercel-ip-country") ??
    req.headers.get("x-country-code") ??
    ""
  ).trim().toUpperCase();
  const validDetectedCountry = /^[A-Z]{2}$/.test(detectedHeaderCountry) && detectedHeaderCountry !== "XX"
    ? detectedHeaderCountry
    : null;

  // Public bootstrap (allows pre-sign-in maintenance / version / plans / global flags)
  if (action === "get_public_bootstrap") {
    const [
      { data: plans },
      { data: regionalPricing },
      { data: globalConfig },
      { data: versionPolicy },
      { data: featurePerms },
      { data: announcements },
      { data: referralConfig },
      { data: cardProviders },
    ] = await Promise.all([
      supabase.from("beyond_subscription_plans").select("*").eq("is_active", true).order("sort_order"),
      supabase.from("beyond_regional_pricing").select("*").eq("is_active", true),
      supabase.from("beyond_global_config").select("*").eq("id", "default").maybeSingle(),
      supabase.from("beyond_app_version_policies").select("*").eq("platform", "android").maybeSingle(),
      supabase.from("beyond_feature_permissions").select("*"),
      supabase.from("beyond_announcements").select("*").eq("is_active", true).order("created_at", { ascending: false }).limit(5),
      supabase.from("beyond_referral_config").select("*").eq("is_active", true),
      supabase.from("beyond_card_payment_providers").select("provider_key,display_name,is_enabled,mode,supported_currencies").eq("is_enabled", true),
    ]);

    const cmsChannels = await fetchPublishedChannelsBundle(supabase, globalConfig);

    return jsonResponse({
      detectedCountryCode: validDetectedCountry,
      plans: plans ?? [],
      regionalPricing: regionalPricing ?? [],
      globalConfig: globalConfig ?? null,
      versionPolicy: versionPolicy ?? null,
      featurePermissions: featurePerms ?? [],
      announcements: announcements ?? [],
      referralConfig: referralConfig ?? [],
      cardProviders: cardProviders ?? [],
      ...cmsChannels,
    });
  }

  // All remaining actions require cryptographic Firebase/Google user authentication
  const verified = await authenticateRequest(req);
  if (!verified) {
    return unauthorizedResponse("Valid Google / Firebase sign-in token required");
  }

  try {
    const userRow = await ensureBeyondUserRecord(supabase, verified, {
      countryCode: validDetectedCountry ?? (typeof body?.countryCode === "string" ? body.countryCode : undefined),
      timezone: typeof body?.timezone === "string" ? body.timezone : undefined,
      handle: typeof body?.handle === "string" ? body.handle : undefined,
    });

    if (userRow.account_status === "SUSPENDED" && action !== "get_bootstrap") {
      return forbiddenResponse(
        userRow.suspension_reason
          ? `Account suspended: ${userRow.suspension_reason}`
          : "Your account is currently suspended. Contact support."
      );
    }

    const adminAccess = await resolveAdminAccess(supabase, verified);

    switch (action) {
      case "get_bootstrap": {
        const userCreatedAt = typeof userRow?.created_at === "string" && userRow.created_at.trim()
          ? userRow.created_at.trim()
          : null;

        let notifHistoryQuery = supabase
          .from("beyond_notification_history")
          .select("*")
          .eq("user_id", verified.userId);
        let announcementsQuery = supabase
          .from("beyond_announcements")
          .select("*")
          .eq("is_active", true);
        if (userCreatedAt) {
          notifHistoryQuery = notifHistoryQuery.gte("sent_at", userCreatedAt);
          announcementsQuery = announcementsQuery.gte("created_at", userCreatedAt);
        }

        const [
          entitlements,
          { data: plans },
          { data: regionalPricing },
          { data: globalConfig },
          { data: versionPolicy },
          { data: featurePerms },
          { data: announcements },
          { data: referralConfig },
          { data: myReferrals },
          { data: myRewards },
          { data: myPayments },
          { data: notifPrefs },
          { data: follows },
          { data: notifHistory },
          { data: cardProviders },
        ] = await Promise.all([
          computeUserEntitlements(supabase, verified.userId),
          supabase.from("beyond_subscription_plans").select("*").eq("is_active", true).order("sort_order"),
          supabase.from("beyond_regional_pricing").select("*").eq("is_active", true),
          supabase.from("beyond_global_config").select("*").eq("id", "default").maybeSingle(),
          supabase.from("beyond_app_version_policies").select("*").eq("platform", "android").maybeSingle(),
          supabase.from("beyond_feature_permissions").select("*"),
          announcementsQuery.order("created_at", { ascending: false }).limit(8),
          supabase.from("beyond_referral_config").select("*").eq("is_active", true),
          supabase.from("beyond_referrals").select("*").eq("inviter_user_id", verified.userId).order("created_at", { ascending: false }),
          supabase.from("beyond_referral_rewards").select("*").eq("user_id", verified.userId).order("created_at", { ascending: false }),
          supabase.from("beyond_bankily_payments").select("*").eq("user_id", verified.userId).order("created_at", { ascending: false }).limit(15),
          supabase.from("beyond_notification_preferences").select("*").eq("user_id", verified.userId).maybeSingle(),
          supabase.from("beyond_user_follows").select("*").eq("user_id", verified.userId).order("created_at", { ascending: false }),
          notifHistoryQuery.order("sent_at", { ascending: false }).limit(25),
          supabase.from("beyond_card_payment_providers").select("provider_key,display_name,is_enabled,mode,supported_currencies").eq("is_enabled", true),
        ]);

        const tierFilter = entitlements.isPremium ? "PREMIUM" : "FREE";
        const nowMs = Date.now();
        const userCreatedMs = userCreatedAt ? Date.parse(userCreatedAt) : NaN;
        const activeAnnouncements = (announcements ?? []).filter((a: any) => {
          if (a.target_tier !== "ALL" && a.target_tier !== tierFilter) return false;
          if (a.starts_at && Date.parse(a.starts_at) > nowMs) return false;
          if (a.ends_at && Date.parse(a.ends_at) <= nowMs) return false;
          if (Number.isFinite(userCreatedMs) && a.created_at) {
            const annMs = Date.parse(a.created_at);
            if (Number.isFinite(annMs) && annMs < userCreatedMs) return false;
          }
          return true;
        });

        const signedPayments = await Promise.all(
          (myPayments ?? []).map(async (p: any) => {
            let previewUrl: string | null = null;
            if (p.screenshot_path) {
              const { data: signed } = await supabase.storage
                .from("payment-proofs")
                .createSignedUrl(p.screenshot_path, 600);
              previewUrl = signed?.signedUrl ?? null;
            }
            return { ...p, screenshot_preview_url: previewUrl };
          })
        );

        const cmsChannels = await fetchPublishedChannelsBundle(supabase, globalConfig);

        return jsonResponse({
          detectedCountryCode: validDetectedCountry,
          user: userRow,
          adminAccess,
          entitlements,
          featurePermissions: featurePerms ?? [],
          plans: plans ?? [],
          regionalPricing: regionalPricing ?? [],
          globalConfig: globalConfig ?? null,
          versionPolicy: versionPolicy ?? null,
          announcements: activeAnnouncements,
          referralConfig: referralConfig ?? [],
          referrals: myReferrals ?? [],
          referralRewards: myRewards ?? [],
          myPayments: signedPayments,
          notificationPreferences: notifPrefs ?? null,
          follows: follows ?? [],
          notificationHistory: notifHistory ?? [],
          cardProviders: cardProviders ?? [],
          ...cmsChannels,
        });
      }

      case "register_device_token": {
        const fcmToken = String(body?.fcmToken ?? "").trim();
        if (!fcmToken) return jsonResponse({ error: "Missing fcmToken" }, 400);
        const nowIso = new Date().toISOString();
        const { error } = await supabase.from("beyond_device_tokens").upsert({
          user_id: verified.userId,
          fcm_token: fcmToken,
          platform: "android",
          app_version_code: Number(body?.appVersionCode ?? 1) || 1,
          timezone: String(body?.timezone ?? userRow.timezone ?? "UTC"),
          is_active: true,
          last_seen_at: nowIso,
        }, { onConflict: "fcm_token" });
        if (error) throw error;
        return jsonResponse({ ok: true });
      }

      case "get_pending_notifications": {
        const userCreatedAt = typeof userRow?.created_at === "string" && userRow.created_at.trim()
          ? userRow.created_at.trim()
          : null;
        let pendingNotifQuery = supabase
          .from("beyond_notification_history")
          .select("*")
          .eq("user_id", verified.userId);
        let pendingAnnQuery = supabase
          .from("beyond_announcements")
          .select("*")
          .eq("is_active", true);
        if (userCreatedAt) {
          pendingNotifQuery = pendingNotifQuery.gte("sent_at", userCreatedAt);
          pendingAnnQuery = pendingAnnQuery.gte("created_at", userCreatedAt);
        }
        const [
          { data: notifHistory, error: histErr },
          { data: announcements },
        ] = await Promise.all([
          pendingNotifQuery.order("sent_at", { ascending: false }).limit(40),
          pendingAnnQuery.order("created_at", { ascending: false }).limit(8),
        ]);
        if (histErr) throw histErr;
        return jsonResponse({
          userCreatedAt,
          notificationHistory: notifHistory ?? [],
          announcements: announcements ?? [],
        });
      }

      case "apply_referral_code": {
        const rawCode = String(body?.referralCode ?? "").trim().toUpperCase();
        if (!rawCode) return jsonResponse({ error: "Enter a referral code" }, 400);
        if (userRow.referred_by_user_id) {
          return jsonResponse({ error: "Referral code already applied to your account" }, 409);
        }

        const { data: priorSubs } = await supabase
          .from("beyond_user_subscriptions")
          .select("id")
          .eq("user_id", verified.userId)
          .limit(1);
        if (priorSubs && priorSubs.length > 0) {
          return jsonResponse({ error: "Referral codes only apply to new members before their first subscription" }, 400);
        }

        const { data: inviter } = await supabase
          .from("beyond_users")
          .select("user_id, email, referral_code")
          .eq("referral_code", rawCode)
          .maybeSingle();

        if (!inviter) {
          return jsonResponse({ error: "Referral code not found" }, 404);
        }
        if (inviter.user_id === verified.userId || inviter.email === verified.email) {
          return jsonResponse({ error: "Self-referrals are not allowed" }, 400);
        }

        await supabase
          .from("beyond_users")
          .update({ referred_by_user_id: inviter.user_id, updated_at: new Date().toISOString() })
          .eq("user_id", verified.userId);

        const { error: refErr } = await supabase.from("beyond_referrals").insert({
          inviter_user_id: inviter.user_id,
          invited_user_id: verified.userId,
          referral_code_used: rawCode,
          status: "PENDING",
        });
        if (refErr) {
          return jsonResponse({ error: "Unable to attach referral right now" }, 400);
        }

        return jsonResponse({ ok: true, message: "Referral linked! Reward unlocks after your first qualifying purchase." });
      }

      case "submit_bankily_payment": {
        const planKey = String(body?.planKey ?? "").trim();
        const paymentMethodRaw = String(body?.paymentMethod ?? "bankily").trim().toLowerCase();
        const paymentMethod = ["bankily", "sedad", "masrivi", "bimbank"].includes(paymentMethodRaw)
          ? paymentMethodRaw
          : "bankily";
        const methodLabels: Record<string, string> = {
          bankily: "Bankily",
          sedad: "Sedad",
          masrivi: "Masrivi",
          bimbank: "Bimbank",
        };
        const methodLabel = methodLabels[paymentMethod] ?? "Bankily";
        const countryCode = String(body?.countryCode ?? "MR").trim().toUpperCase();
        const senderPhone = String(body?.senderPhone ?? "").trim().slice(0, 40);
        const txRef = String(body?.transactionReference ?? "").trim().slice(0, 80);
        const activationMode = body?.activationMode === "CODE" ? "CODE" : "DIRECT";
        const imageBase64 = String(body?.screenshotBase64 ?? "").trim();
        const preferredWhatsapp = String(body?.preferredWhatsapp ?? "").trim();

        const { data: plan } = await supabase
          .from("beyond_subscription_plans")
          .select("*")
          .eq("plan_key", planKey)
          .eq("is_active", true)
          .maybeSingle();

        if (!plan) return jsonResponse({ error: "Selected plan not available" }, 400);

        const { data: globalCfg } = await supabase
          .from("beyond_global_config")
          .select("*")
          .eq("id", "default")
          .maybeSingle();
        if (globalCfg && globalCfg.bankily_enabled === false) {
          return jsonResponse({ error: "Local banking payments are temporarily disabled" }, 403);
        }

        const configuredMethods = Array.isArray(globalCfg?.payment_methods_config)
          ? globalCfg.payment_methods_config
          : [];
        const matchedMethodCfg = configuredMethods.find(
          (m: any) => String(m?.method_key ?? "").toLowerCase() === paymentMethod
        );
        if (matchedMethodCfg && matchedMethodCfg.is_enabled === false) {
          return jsonResponse({ error: `${methodLabel} is temporarily disabled` }, 403);
        }

        const targetPhone = String(
          matchedMethodCfg?.phone || globalCfg?.bankily_phone || "26749039"
        ).trim();
        const defaultWhatsapp = String(
          preferredWhatsapp ||
          matchedMethodCfg?.whatsapp_number ||
          globalCfg?.whatsapp_number ||
          "+22226749039"
        ).trim();

        const { data: regPrice } = await supabase
          .from("beyond_regional_pricing")
          .select("*")
          .eq("country_code", countryCode)
          .eq("plan_key", planKey)
          .eq("is_active", true)
          .maybeSingle();

        const expectedAmount = regPrice ? Number(regPrice.amount) : Number(plan.price_mru);
        const currency = regPrice ? String(regPrice.currency_code) : "MRU";
        const referenceCode = String(body?.clientReference ?? "").trim().toUpperCase() ||
          generateCryptoCode("BNK", 2, 4);

        let screenshotPath: string | null = null;
        if (imageBase64) {
          const decoded = decodeValidatedImageBase64(imageBase64);
          if (!decoded) {
            return jsonResponse({ error: "Invalid image format or file too large (max 5 MB JPG/PNG/WEBP)" }, 400);
          }
          screenshotPath = `${verified.userId}/${Date.now()}_${referenceCode}.${decoded.ext}`;
          const { error: uploadErr } = await supabase.storage
            .from("payment-proofs")
            .upload(screenshotPath, decoded.bytes, {
              contentType: decoded.mime,
              upsert: false,
            });
          if (uploadErr) {
            return jsonResponse({ error: `Upload failed: ${uploadErr.message}` }, 500);
          }
        }

        const { data: paymentRow, error: insErr } = await supabase
          .from("beyond_bankily_payments")
          .insert({
            user_id: verified.userId,
            plan_key: planKey,
            payment_method: paymentMethod,
            target_phone: targetPhone,
            target_whatsapp: defaultWhatsapp,
            country_code: countryCode,
            amount_expected: expectedAmount,
            currency,
            reference_code: referenceCode,
            sender_phone: senderPhone || null,
            transaction_reference: txRef || null,
            screenshot_path: screenshotPath,
            activation_mode: activationMode,
            status: "PENDING",
          })
          .select("*")
          .single();

        if (insErr) {
          return jsonResponse({ error: insErr.message }, 400);
        }

        const summaryText =
          `Beyond Subscription Payment (${referenceCode})\n` +
          `Method: ${methodLabel} (To: ${targetPhone})\n` +
          `Plan: ${plan.title}\n` +
          `Amount: ${expectedAmount} ${currency}\n` +
          `Activation: ${activationMode}\n` +
          `Account Email: ${verified.email}\n` +
          (senderPhone ? `Sender Phone: ${senderPhone}\n` : "") +
          (txRef ? `Transaction ID: ${txRef}\n` : "") +
          `\nPlease find my ${methodLabel} payment screenshot attached below.`;

        const whatsappAutoSent = globalCfg?.whatsapp_business_enabled === true
          ? await trySendWhatsAppOwnerNotification(summaryText)
          : false;

        if (whatsappAutoSent) {
          await supabase
            .from("beyond_bankily_payments")
            .update({ whatsapp_forwarded: true })
            .eq("id", paymentRow.id);
        }

        // Push notification to Owner & active Payment Reviewers
        const { data: reviewers } = await supabase
          .from("beyond_admin_roles")
          .select("user_id, email, display_name, whatsapp_number, permissions, role_name")
          .eq("is_active", true);
        const reviewerUserIds = (reviewers ?? [])
          .filter((r: any) =>
            r.user_id &&
            (r.role_name === "OWNER" || r.permissions?.payments === true)
          )
          .map((r: any) => String(r.user_id));
        if (reviewerUserIds.length > 0) {
          await dispatchPushToUsers(supabase, {
            userIds: reviewerUserIds,
            categoryKey: "admin_payment",
            dedupePrefix: `bankily_new_${paymentRow.id}`,
            title: `${methodLabel} Payment Pending (${expectedAmount} ${currency})`,
            body: `${verified.displayName} submitted ${methodLabel} proof ${referenceCode} for ${plan.title}.`,
            deepLinkType: "ADMIN_PAYMENTS",
            deepLinkId: paymentRow.id,
            bypassPreferences: true,
          });
        }

        return jsonResponse({
          ok: true,
          payment: paymentRow,
          whatsappAutoSent,
          whatsappShareText: summaryText,
          whatsappTargetNumber: defaultWhatsapp,
        });
      }

      case "redeem_code": {
        const rawCode = String(body?.code ?? "").trim().toUpperCase();
        if (!rawCode) return jsonResponse({ error: "Enter a redemption code" }, 400);

        const { data: rpcRes, error: rpcErr } = await supabase.rpc("beyond_redeem_code_atomic", {
          p_code: rawCode,
          p_user_id: verified.userId,
        });
        if (rpcErr) return jsonResponse({ error: rpcErr.message }, 500);
        if (!rpcRes?.ok) {
          return jsonResponse({ error: rpcRes?.error ?? "Invalid code" }, 400);
        }

        if (rpcRes.is_paid_qualifying) {
          await processQualifyingPurchaseReferral(
            supabase,
            verified.userId,
            String(rpcRes.plan_key),
            `code_${rawCode}`
          );
        }

        await writeAuditLog(supabase, verified, adminAccess.roleName, "REDEEM_CODE", "redemption_code", rawCode, {
          planKey: rpcRes.plan_key,
          expiresAt: rpcRes.expires_at,
        });

        await dispatchPushToUsers(supabase, {
          userIds: [verified.userId],
          categoryKey: "subscription",
          dedupePrefix: `code_redeemed_${rawCode}`,
          title: "Premium Activated!",
          body: `Your code unlocked ${rpcRes.duration_days} days of Beyond Premium.`,
          deepLinkType: "PROFILE_SUBSCRIPTION",
          deepLinkId: "active",
          bypassPreferences: true,
        });

        const entitlements = await computeUserEntitlements(supabase, verified.userId);
        return jsonResponse({ ok: true, redemption: rpcRes, entitlements });
      }

      case "update_notification_preferences": {
        const p = body?.preferences ?? {};
        const clampInt = (val: unknown, min: number, max: number, fallback: number) => {
          const n = Number(val);
          return Number.isFinite(n) ? Math.min(max, Math.max(min, Math.round(n))) : fallback;
        };
        const payload = {
          user_id: verified.userId,
          push_enabled: p.push_enabled !== false,
          new_movies: p.new_movies !== false,
          new_tv_shows: p.new_tv_shows !== false,
          personalized_recs: p.personalized_recs !== false,
          match_reminders: p.match_reminders !== false,
          reminder_minutes_before: clampInt(p.reminder_minutes_before, 5, 240, 45),
          morning_schedule: p.morning_schedule !== false,
          morning_hour_local: clampInt(p.morning_hour_local, 5, 12, 9),
          lineup_alerts: p.lineup_alerts !== false,
          highlights_alerts: p.highlights_alerts !== false,
          live_goals_cards: Boolean(p.live_goals_cards),
          live_halftime_fulltime: Boolean(p.live_halftime_fulltime),
          quiet_hours_enabled: Boolean(p.quiet_hours_enabled),
          quiet_start_hour: clampInt(p.quiet_start_hour, 0, 23, 23),
          quiet_end_hour: clampInt(p.quiet_end_hour, 0, 23, 7),
          daily_cap: clampInt(p.daily_cap, 1, 50, 10),
          timezone: String(p.timezone ?? userRow.timezone ?? "UTC").slice(0, 64),
          updated_at: new Date().toISOString(),
        };
        const { data, error } = await supabase
          .from("beyond_notification_preferences")
          .upsert(payload, { onConflict: "user_id" })
          .select("*")
          .single();
        if (error) throw error;
        return jsonResponse({ ok: true, preferences: data });
      }

      case "toggle_follow": {
        const followType = String(body?.followType ?? "").toUpperCase();
        const entityId = String(body?.entityId ?? "").trim();
        const entityName = String(body?.entityName ?? entityId).trim().slice(0, 120);
        if (!["TEAM", "COMPETITION", "MATCH", "MEDIA"].includes(followType) || !entityId) {
          return jsonResponse({ error: "Invalid follow target" }, 400);
        }

        const { data: existing } = await supabase
          .from("beyond_user_follows")
          .select("id")
          .eq("user_id", verified.userId)
          .eq("follow_type", followType)
          .eq("entity_id", entityId)
          .maybeSingle();

        let following = false;
        if (existing) {
          await supabase.from("beyond_user_follows").delete().eq("id", existing.id);
          following = false;
        } else {
          await supabase.from("beyond_user_follows").insert({
            user_id: verified.userId,
            follow_type: followType,
            entity_id: entityId,
            entity_name: entityName,
          });
          following = true;
        }
        const { data: allFollows } = await supabase
          .from("beyond_user_follows")
          .select("*")
          .eq("user_id", verified.userId)
          .order("created_at", { ascending: false });
        return jsonResponse({ ok: true, following, follows: allFollows ?? [] });
      }

      case "initiate_card_checkout": {
        const planKey = String(body?.planKey ?? "").trim();
        const providerKey = String(body?.providerKey ?? "stripe").trim();
        const [{ data: provider }, { data: globalCfg }, { data: plan }] = await Promise.all([
          supabase
            .from("beyond_card_payment_providers")
            .select("*")
            .eq("provider_key", providerKey)
            .eq("is_enabled", true)
            .maybeSingle(),
          supabase
            .from("beyond_global_config")
            .select("card_payments_enabled,card_payment_link")
            .eq("id", "default")
            .maybeSingle(),
          supabase
            .from("beyond_subscription_plans")
            .select("*")
            .eq("plan_key", planKey)
            .eq("is_active", true)
            .maybeSingle(),
        ]);

        if (!plan) return jsonResponse({ error: "Invalid plan" }, 400);
        if (globalCfg && globalCfg.card_payments_enabled === false) {
          return jsonResponse({
            error: "Card payments are currently disabled. Please use Bankily, Sedad, Masrivi, or Bimbank.",
          }, 400);
        }

        const directCardLink = String(globalCfg?.card_payment_link ?? "").trim();
        const template = String(provider?.checkout_url_template ?? "").trim() || directCardLink;
        if (!template) {
          return jsonResponse({
            error: "No card payment link is configured yet. Please pay via Bankily, Sedad, Masrivi, or Bimbank.",
          }, 400);
        }

        const extId = generateCryptoCode("CRD", 2, 6);
        await supabase.from("beyond_card_transactions").insert({
          user_id: verified.userId,
          plan_key: planKey,
          provider_key: provider?.provider_key ?? "direct_link",
          external_payment_id: extId,
          amount: Number(plan.price_usd),
          currency: "USD",
          status: "PENDING",
        });

        const checkoutUrl = template
          .replace("{plan_key}", encodeURIComponent(planKey))
          .replace("{plan}", encodeURIComponent(planKey))
          .replace("{user_id}", encodeURIComponent(verified.userId))
          .replace("{reference}", encodeURIComponent(extId))
          .replace("{email}", encodeURIComponent(verified.email));

        return jsonResponse({ ok: true, checkoutUrl, externalPaymentId: extId });
      }

      default:
        return jsonResponse({ error: `Unknown action: ${action}` }, 400);
    }
  } catch (err) {
    return jsonResponse({ error: extractErrorMessage(err) }, 500);
  }
});
