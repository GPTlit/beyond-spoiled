import { SupabaseClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";

export interface EntitlementSnapshot {
  tier: "FREE" | "PREMIUM";
  isPremium: boolean;
  activePlanKey: string | null;
  subscriptionSource: string | null;
  expiresAt: string | null;
  daysRemaining: number;
  features: Record<string, boolean>;
}

export async function computeUserEntitlements(
  supabase: SupabaseClient,
  userId: string
): Promise<EntitlementSnapshot> {
  const nowIso = new Date().toISOString();

  // Auto-downgrade / mark expired subscriptions whose expiry has elapsed
  await supabase
    .from("beyond_user_subscriptions")
    .update({ status: "EXPIRED", updated_at: nowIso })
    .eq("user_id", userId)
    .in("status", ["ACTIVE", "TRIAL"])
    .lte("expires_at", nowIso);

  const { data: activeSubs } = await supabase
    .from("beyond_user_subscriptions")
    .select("*")
    .eq("user_id", userId)
    .in("status", ["ACTIVE", "TRIAL"])
    .gt("expires_at", nowIso)
    .order("expires_at", { ascending: false });

  const latest = Array.isArray(activeSubs) && activeSubs.length > 0 ? activeSubs[0] : null;
  const isPremium = Boolean(latest);
  const expiresAt = latest ? String(latest.expires_at) : null;
  const daysRemaining = expiresAt
    ? Math.max(0, Math.ceil((Date.parse(expiresAt) - Date.now()) / 86_400_000))
    : 0;

  const [{ data: globalPerms }, { data: overrides }] = await Promise.all([
    supabase.from("beyond_feature_permissions").select("*"),
    supabase
      .from("beyond_user_feature_overrides")
      .select("*")
      .eq("user_id", userId),
  ]);

  const overrideMap = new Map<string, boolean>();
  for (const ov of overrides ?? []) {
    if (!ov.expires_at || Date.parse(ov.expires_at) > Date.now()) {
      overrideMap.set(String(ov.feature_key), Boolean(ov.granted));
    }
  }

  const features: Record<string, boolean> = {};
  for (const perm of globalPerms ?? []) {
    const key = String(perm.feature_key);
    if (!perm.is_globally_enabled || perm.access_tier === "DISABLED") {
      features[key] = overrideMap.get(key) === true ? true : false;
      continue;
    }
    if (overrideMap.has(key)) {
      features[key] = Boolean(overrideMap.get(key));
      continue;
    }
    switch (perm.access_tier) {
      case "FREE":
        features[key] = true;
        break;
      case "PREMIUM":
        features[key] = isPremium;
        break;
      default:
        features[key] = false;
        break;
    }
  }

  return {
    tier: isPremium ? "PREMIUM" : "FREE",
    isPremium,
    activePlanKey: latest ? String(latest.plan_key) : null,
    subscriptionSource: latest ? String(latest.source) : null,
    expiresAt,
    daysRemaining,
    features,
  };
}

export async function grantSubscriptionDuration(
  supabase: SupabaseClient,
  params: {
    userId: string;
    planKey: string;
    durationDays: number;
    source: "BANKILY" | "CARD" | "REDEMPTION_CODE" | "REFERRAL_REWARD" | "ADMIN_MANUAL" | "TRIAL";
    paidAmount?: number;
    currency?: string;
    isPaidQualifying?: boolean;
    notes?: string;
  }
) {
  const now = new Date();
  const nowIso = now.toISOString();

  const { data: activeSubs } = await supabase
    .from("beyond_user_subscriptions")
    .select("expires_at")
    .eq("user_id", params.userId)
    .in("status", ["ACTIVE", "TRIAL"])
    .gt("expires_at", nowIso)
    .order("expires_at", { ascending: false })
    .limit(1);

  const baseMs = activeSubs && activeSubs.length > 0
    ? Math.max(Date.parse(activeSubs[0].expires_at), now.getTime())
    : now.getTime();
  const expiresIso = new Date(baseMs + params.durationDays * 86_400_000).toISOString();

  const status = params.source === "TRIAL" ? "TRIAL" : "ACTIVE";
  const { data, error } = await supabase
    .from("beyond_user_subscriptions")
    .insert({
      user_id: params.userId,
      plan_key: params.planKey,
      status,
      source: params.source,
      paid_amount: params.paidAmount ?? 0,
      currency: params.currency ?? "USD",
      is_paid_qualifying: Boolean(params.isPaidQualifying),
      starts_at: new Date(baseMs).toISOString(),
      expires_at: expiresIso,
      notes: params.notes ?? null,
    })
    .select("*")
    .single();
  if (error) throw error;
  return data;
}

export async function processQualifyingPurchaseReferral(
  supabase: SupabaseClient,
  invitedUserId: string,
  planKey: string,
  paymentReferenceId: string
): Promise<{ qualified: boolean; rewardIssued?: string; reason?: string }> {
  const { data: cfgGlobal } = await supabase
    .from("beyond_global_config")
    .select("referrals_enabled")
    .eq("id", "default")
    .maybeSingle();
  if (cfgGlobal && cfgGlobal.referrals_enabled === false) {
    return { qualified: false, reason: "Referrals disabled globally" };
  }

  const { data: referral } = await supabase
    .from("beyond_referrals")
    .select("*")
    .eq("invited_user_id", invitedUserId)
    .maybeSingle();

  if (!referral || referral.status !== "PENDING") {
    return { qualified: false, reason: "No pending referral for user" };
  }

  if (referral.inviter_user_id === invitedUserId) {
    await supabase
      .from("beyond_referrals")
      .update({ status: "FLAGGED_FRAUD", fraud_reason: "Self-referral attempt" })
      .eq("id", referral.id);
    return { qualified: false, reason: "Self-referral blocked" };
  }

  // Verify inviter has had an active paid qualifying subscription (>= 1 month)
  const { data: inviterPaidSubs } = await supabase
    .from("beyond_user_subscriptions")
    .select("id, expires_at, status, is_paid_qualifying")
    .eq("user_id", referral.inviter_user_id)
    .eq("is_paid_qualifying", true)
    .in("status", ["ACTIVE"])
    .gt("expires_at", new Date().toISOString())
    .limit(1);

  if (!inviterPaidSubs || inviterPaidSubs.length === 0) {
    return { qualified: false, reason: "Inviter does not hold an active paid >=1 month subscription" };
  }

  const { data: rule } = await supabase
    .from("beyond_referral_config")
    .select("*")
    .eq("plan_key", planKey)
    .eq("is_active", true)
    .maybeSingle();

  const nowIso = new Date().toISOString();
  await supabase
    .from("beyond_referrals")
    .update({
      status: "QUALIFIED",
      qualifying_plan_key: planKey,
      qualifying_payment_id: paymentReferenceId,
      qualified_at: nowIso,
    })
    .eq("id", referral.id);

  if (!rule) {
    return { qualified: true, reason: "No reward rule configured for plan" };
  }

  // Invited user optional bonus days if configured
  const bonusDays = Number(rule.invited_bonus_days ?? 0);
  if (bonusDays > 0) {
    await grantSubscriptionDuration(supabase, {
      userId: invitedUserId,
      planKey,
      durationDays: bonusDays,
      source: "REFERRAL_REWARD",
      isPaidQualifying: false,
      notes: `Invited friend bonus (+${bonusDays}d) for ${planKey}`,
    });
  }

  if (rule.inviter_reward_type === "MILESTONE_FREE_MONTH") {
    const threshold = Math.max(1, Number(rule.milestone_threshold ?? 3));
    const { data: pendingMilestones } = await supabase
      .from("beyond_referrals")
      .select("id")
      .eq("inviter_user_id", referral.inviter_user_id)
      .eq("qualifying_plan_key", planKey)
      .eq("status", "QUALIFIED")
      .order("qualified_at", { ascending: true });

    if (pendingMilestones && pendingMilestones.length >= threshold) {
      const batchIds = pendingMilestones.slice(0, threshold).map((r: any) => r.id);
      await supabase
        .from("beyond_referrals")
        .update({ status: "REWARDED" })
        .in("id", batchIds);

      const grantDays = Math.max(1, Math.round(Number(rule.inviter_reward_value ?? 30)));
      await grantSubscriptionDuration(supabase, {
        userId: referral.inviter_user_id,
        planKey: "1_month",
        durationDays: grantDays,
        source: "REFERRAL_REWARD",
        isPaidQualifying: false,
        notes: `Referral milestone (${threshold} x ${planKey})`,
      });
      await supabase.from("beyond_referral_rewards").insert({
        user_id: referral.inviter_user_id,
        referral_id: referral.id,
        reward_type: "FREE_MONTH",
        reward_value: grantDays,
        plan_key: planKey,
        status: "APPLIED",
        applied_at: nowIso,
      });
      await dispatchPushToUsers(supabase, {
        userIds: [referral.inviter_user_id],
        categoryKey: "referral_reward",
        dedupePrefix: `ref_milestone_${referral.id}`,
        title: "Free Month Unlocked!",
        body: `${threshold} friends joined Beyond Premium (${planKey}). 1 free month has been added to your account.`,
        deepLinkType: "PROFILE_SUBSCRIPTION",
        deepLinkId: "referrals",
        bypassPreferences: true,
      });
      return { qualified: true, rewardIssued: `FREE_${grantDays}_DAYS` };
    }
    return { qualified: true, rewardIssued: "MILESTONE_PROGRESS" };
  }

  if (rule.inviter_reward_type === "PERCENT_DISCOUNT") {
    const pct = Number(rule.inviter_reward_value ?? 50);
    await supabase.from("beyond_referrals").update({ status: "REWARDED" }).eq("id", referral.id);
    await supabase.from("beyond_referral_rewards").insert({
      user_id: referral.inviter_user_id,
      referral_id: referral.id,
      reward_type: "PERCENT_DISCOUNT",
      reward_value: pct,
      plan_key: planKey,
      status: "AVAILABLE",
    });
    await dispatchPushToUsers(supabase, {
      userIds: [referral.inviter_user_id],
      categoryKey: "referral_reward",
      dedupePrefix: `ref_disc_${referral.id}`,
      title: `${pct}% Off Referral Reward`,
      body: `Your referred friend purchased ${planKey}. You unlocked ${pct}% off your next ${planKey} plan.`,
      deepLinkType: "PROFILE_SUBSCRIPTION",
      deepLinkId: "referrals",
      bypassPreferences: true,
    });
    return { qualified: true, rewardIssued: `DISCOUNT_${pct}_PCT` };
  }

  if (rule.inviter_reward_type === "FREE_MONTHS") {
    const months = Math.max(1, Math.round(Number(rule.inviter_reward_value ?? 2)));
    const grantDays = months * 30;
    await supabase.from("beyond_referrals").update({ status: "REWARDED" }).eq("id", referral.id);
    await grantSubscriptionDuration(supabase, {
      userId: referral.inviter_user_id,
      planKey,
      durationDays: grantDays,
      source: "REFERRAL_REWARD",
      isPaidQualifying: false,
      notes: `Referral bonus (+${months} free months from ${planKey})`,
    });
    await supabase.from("beyond_referral_rewards").insert({
      user_id: referral.inviter_user_id,
      referral_id: referral.id,
      reward_type: "FREE_MONTHS",
      reward_value: months,
      plan_key: planKey,
      status: "APPLIED",
      applied_at: nowIso,
    });
    await dispatchPushToUsers(supabase, {
      userIds: [referral.inviter_user_id],
      categoryKey: "referral_reward",
      dedupePrefix: `ref_months_${referral.id}`,
      title: `+${months} Free Months Added!`,
      body: `Your friend upgraded to ${planKey}. ${months} bonus months have been added to your Beyond Premium.`,
      deepLinkType: "PROFILE_SUBSCRIPTION",
      deepLinkId: "referrals",
      bypassPreferences: true,
    });
    return { qualified: true, rewardIssued: `FREE_${months}_MONTHS` };
  }

  return { qualified: true };
}

// ============================================================================
// Real FCM HTTP v1 Push Notification Engine
// ============================================================================

let cachedFcmAccessToken: { token: string; expiresAtMs: number; projectId: string } | null = null;

function pemToArrayBuffer(pem: string): ArrayBuffer {
  const b64 = pem
    .replace(/-----BEGIN PRIVATE KEY-----/g, "")
    .replace(/-----END PRIVATE KEY-----/g, "")
    .replace(/\s+/g, "");
  const binary = atob(b64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes.buffer;
}

function toBase64Url(input: string | Uint8Array): string {
  const bytes = typeof input === "string" ? new TextEncoder().encode(input) : input;
  let bin = "";
  for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
  return btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

async function getFcmOAuthToken(): Promise<{ token: string; projectId: string } | null> {
  const rawJson = (Deno.env.get("FCM_SERVICE_ACCOUNT_JSON") ?? "").trim();
  if (!rawJson) return null;

  const now = Date.now();
  if (cachedFcmAccessToken && cachedFcmAccessToken.expiresAtMs > now + 60_000) {
    return { token: cachedFcmAccessToken.token, projectId: cachedFcmAccessToken.projectId };
  }

  const sa = JSON.parse(rawJson);
  const projectId = String(sa.project_id ?? "").trim();
  const clientEmail = String(sa.client_email ?? "").trim();
  const privateKeyPem = String(sa.private_key ?? "").trim();
  if (!projectId || !clientEmail || !privateKeyPem) return null;

  const iat = Math.floor(now / 1000);
  const exp = iat + 3600;
  const header = toBase64Url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claim = toBase64Url(
    JSON.stringify({
      iss: clientEmail,
      scope: "https://www.googleapis.com/auth/firebase.messaging",
      aud: "https://oauth2.googleapis.com/token",
      iat,
      exp,
    })
  );

  const key = await crypto.subtle.importKey(
    "pkcs8",
    pemToArrayBuffer(privateKeyPem),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const sigBuf = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    key,
    new TextEncoder().encode(`${header}.${claim}`)
  );
  const jwt = `${header}.${claim}.${toBase64Url(new Uint8Array(sigBuf))}`;

  const tokenResp = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: `grant_type=urn:ietf:params:oauth:grant-type:jwt-bearer&assertion=${encodeURIComponent(jwt)}`,
  });
  if (!tokenResp.ok) return null;
  const tokenData = await tokenResp.json();
  const accessToken = String(tokenData?.access_token ?? "");
  if (!accessToken) return null;

  cachedFcmAccessToken = {
    token: accessToken,
    projectId,
    expiresAtMs: now + 3300_000,
  };
  return { token: accessToken, projectId };
}

function getLocalHourInTimezone(tz: string): number {
  try {
    const fmt = new Intl.DateTimeFormat("en-US", {
      timeZone: tz || "UTC",
      hour12: false,
      hour: "2-digit",
    });
    const hour = Number(fmt.format(new Date()));
    return Number.isFinite(hour) ? hour % 24 : new Date().getUTCHours();
  } catch {
    return new Date().getUTCHours();
  }
}

function isInsideQuietHours(hourLocal: number, startHour: number, endHour: number): boolean {
  if (startHour === endHour) return false;
  if (startHour < endHour) {
    return hourLocal >= startHour && hourLocal < endHour;
  }
  return hourLocal >= startHour || hourLocal < endHour;
}

export async function dispatchPushToUsers(
  supabase: SupabaseClient,
  opts: {
    userIds: string[];
    categoryKey: string;
    dedupePrefix: string;
    title: string;
    body: string;
    deepLinkType: string;
    deepLinkId?: string;
    bypassPreferences?: boolean;
  }
): Promise<{ sent: number; skipped: number; failed: number; fcmConfigured: boolean }> {
  const uniqueUsers = Array.from(new Set(opts.userIds.filter(Boolean)));
  if (uniqueUsers.length === 0) {
    return { sent: 0, skipped: 0, failed: 0, fcmConfigured: false };
  }

  const [{ data: prefsRows }, { data: tokensRows }] = await Promise.all([
    supabase.from("beyond_notification_preferences").select("*").in("user_id", uniqueUsers),
    supabase.from("beyond_device_tokens").select("*").in("user_id", uniqueUsers).eq("is_active", true),
  ]);

  const prefByUser = new Map<string, any>((prefsRows ?? []).map((p: any) => [p.user_id, p]));
  const tokensByUser = new Map<string, any[]>();
  for (const t of tokensRows ?? []) {
    const arr = tokensByUser.get(t.user_id) ?? [];
    arr.push(t);
    tokensByUser.set(t.user_id, arr);
  }

  const fcmAuth = await getFcmOAuthToken();
  let sent = 0;
  let queued = 0;
  let skipped = 0;
  let failed = 0;

  const sinceDayIso = new Date(Date.now() - 86_400_000).toISOString();

  for (const userId of uniqueUsers) {
    const dedupeKey = `${opts.dedupePrefix}_${userId}`;
    const { data: existingLog } = await supabase
      .from("beyond_notification_history")
      .select("id")
      .eq("user_id", userId)
      .eq("dedupe_key", dedupeKey)
      .maybeSingle();

    if (existingLog) {
      skipped++;
      continue;
    }

    const pref = prefByUser.get(userId);
    if (!opts.bypassPreferences && pref) {
      if (pref.push_enabled === false) {
        skipped++;
        continue;
      }
      const categoryEnabled =
        opts.categoryKey === "new_movies" ? pref.new_movies !== false :
        opts.categoryKey === "new_tv_shows" ? pref.new_tv_shows !== false :
        opts.categoryKey === "recommendations" ? pref.personalized_recs !== false :
        opts.categoryKey === "match_reminders" ? pref.match_reminders !== false :
        opts.categoryKey === "morning_schedule" ? pref.morning_schedule !== false :
        opts.categoryKey === "lineups" ? pref.lineup_alerts !== false :
        opts.categoryKey === "highlights" ? pref.highlights_alerts !== false :
        opts.categoryKey === "live_events" ? (pref.live_goals_cards === true || pref.live_halftime_fulltime === true) :
        true;

      if (!categoryEnabled) {
        skipped++;
        continue;
      }

      if (pref.quiet_hours_enabled) {
        const localHour = getLocalHourInTimezone(pref.timezone || "UTC");
        if (isInsideQuietHours(localHour, Number(pref.quiet_start_hour ?? 23), Number(pref.quiet_end_hour ?? 7))) {
          skipped++;
          continue;
        }
      }

      const { count } = await supabase
        .from("beyond_notification_history")
        .select("id", { count: "exact", head: true })
        .eq("user_id", userId)
        .gte("sent_at", sinceDayIso);
      if ((count ?? 0) >= Number(pref.daily_cap ?? 10)) {
        skipped++;
        continue;
      }
    }

    const userTokens = tokensByUser.get(userId) ?? [];
    if (userTokens.length === 0 || !fcmAuth) {
      // Persist in-app/offline queue row so target device displays real system notification as soon as it syncs online
      const { error: queueErr } = await supabase.from("beyond_notification_history").insert({
        user_id: userId,
        category_key: opts.categoryKey,
        dedupe_key: dedupeKey,
        title: opts.title,
        body: opts.body,
        deep_link_type: opts.deepLinkType,
        deep_link_id: opts.deepLinkId ?? null,
        status: userTokens.length === 0 ? "IN_APP_QUEUED" : "FCM_UNCONFIGURED",
      });
      if (queueErr) {
        failed++;
      } else {
        queued++;
      }
      continue;
    }

    let userDelivered = false;
    let lastMsgId: string | null = null;
    for (const tokenRow of userTokens) {
      const fcmResp = await fetch(
        `https://fcm.googleapis.com/v1/projects/${fcmAuth.projectId}/messages:send`,
        {
          method: "POST",
          headers: {
            Authorization: `Bearer ${fcmAuth.token}`,
            "Content-Type": "application/json",
          },
          body: JSON.stringify({
            message: {
              token: tokenRow.fcm_token,
              notification: {
                title: opts.title,
                body: opts.body,
              },
              data: {
                beyond_notif_type: opts.deepLinkType,
                beyond_notif_target_id: opts.deepLinkId ?? "",
                beyond_notif_category: opts.categoryKey,
                title: opts.title,
                body: opts.body,
              },
              android: {
                priority: "high",
                notification: {
                  channel_id: "beyond_general_alerts",
                },
              },
            },
          }),
        }
      );

      if (fcmResp.ok) {
        const resJson = await fcmResp.json();
        lastMsgId = String(resJson?.name ?? "");
        userDelivered = true;
      } else {
        const errText = await fcmResp.text();
        if (errText.includes("UNREGISTERED") || errText.includes("INVALID_ARGUMENT")) {
          await supabase
            .from("beyond_device_tokens")
            .update({ is_active: false })
            .eq("id", tokenRow.id);
        }
      }
    }

    if (userDelivered) {
      sent++;
      await supabase.from("beyond_notification_history").insert({
        user_id: userId,
        category_key: opts.categoryKey,
        dedupe_key: dedupeKey,
        title: opts.title,
        body: opts.body,
        deep_link_type: opts.deepLinkType,
        deep_link_id: opts.deepLinkId ?? null,
        status: "SENT",
        fcm_message_id: lastMsgId,
      });
    } else {
      const { error: fallbackQueueErr } = await supabase.from("beyond_notification_history").insert({
        user_id: userId,
        category_key: opts.categoryKey,
        dedupe_key: dedupeKey,
        title: opts.title,
        body: opts.body,
        deep_link_type: opts.deepLinkType,
        deep_link_id: opts.deepLinkId ?? null,
        status: "IN_APP_QUEUED",
      });
      if (fallbackQueueErr) {
        failed++;
      } else {
        queued++;
      }
    }
  }

  return { sent, queued, deliveredTotal: sent + queued, skipped, failed, fcmConfigured: Boolean(fcmAuth) };
}
