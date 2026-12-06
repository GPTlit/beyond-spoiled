import { corsHeaders, jsonResponse } from "../_shared/auth.ts";
import { createServiceSupabase } from "../_shared/beyondAuth.ts";
import {
  dispatchPushToUsers,
  grantSubscriptionDuration,
  processQualifyingPurchaseReferral,
} from "../_shared/beyondBusiness.ts";

async function verifyHmacSignature(secret: string, rawBody: string, headerSig: string): Promise<boolean> {
  if (!secret || !headerSig) return false;
  // Support Stripe format "t=...,v1=..." or raw hex HMAC-SHA256
  let candidateHex = headerSig.trim();
  let signedPayload = rawBody;
  if (candidateHex.includes("v1=")) {
    const parts = Object.fromEntries(
      candidateHex.split(",").map((kv) => {
        const [k, v] = kv.split("=");
        return [k?.trim(), v?.trim()];
      })
    );
    if (!parts.t || !parts.v1) return false;
    signedPayload = `${parts.t}.${rawBody}`;
    candidateHex = parts.v1;
  }

  const key = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const sigBuf = await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(signedPayload));
  const computedHex = Array.from(new Uint8Array(sigBuf))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");

  if (computedHex.length !== candidateHex.length) return false;
  let diff = 0;
  for (let i = 0; i < computedHex.length; i++) {
    diff |= computedHex.charCodeAt(i) ^ candidateHex.toLowerCase().charCodeAt(i);
  }
  return diff === 0;
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return jsonResponse({ error: "Method not allowed" }, 405);

  const secret = (Deno.env.get("CARD_WEBHOOK_SECRET") ?? "").trim();
  if (!secret) {
    return jsonResponse({ error: "CARD_WEBHOOK_SECRET is not configured on server" }, 503);
  }

  const rawBody = await req.text();
  const sigHeader =
    req.headers.get("stripe-signature") ??
    req.headers.get("x-webhook-signature") ??
    "";

  const verified = await verifyHmacSignature(secret, rawBody, sigHeader);
  if (!verified) {
    return jsonResponse({ error: "Invalid webhook signature" }, 401);
  }

  let payload: any;
  try {
    payload = JSON.parse(rawBody);
  } catch {
    return jsonResponse({ error: "Malformed JSON" }, 400);
  }

  const eventId = String(payload?.id ?? payload?.event_id ?? "").trim();
  const eventType = String(payload?.type ?? payload?.event_type ?? "").trim();
  if (!eventId || !eventType) {
    return jsonResponse({ error: "Missing event id or type" }, 400);
  }

  const supabase = createServiceSupabase();

  // Idempotency protection: ignore duplicate webhook deliveries
  const { data: existingEvent } = await supabase
    .from("beyond_payment_webhooks")
    .select("event_id")
    .eq("event_id", eventId)
    .maybeSingle();
  if (existingEvent) {
    return jsonResponse({ ok: true, duplicate: true });
  }

  const dataObj = payload?.data?.object ?? payload?.data ?? payload;
  const meta = dataObj?.metadata ?? {};
  const userId = String(meta?.user_id ?? dataObj?.client_reference_id ?? "").trim();
  const planKey = String(meta?.plan_key ?? "1_month").trim();
  const extPaymentId = String(meta?.external_payment_id ?? dataObj?.id ?? eventId).trim();
  const providerKey = String(payload?.provider_key ?? "stripe").trim();
  const amount = Number(dataObj?.amount_total ? dataObj.amount_total / 100 : dataObj?.amount ?? 0);
  const currency = String(dataObj?.currency ?? "usd").toUpperCase();

  await supabase.from("beyond_payment_webhooks").insert({
    event_id: eventId,
    provider_key: providerKey,
    event_type: eventType,
    signature_verified: true,
    raw_payload: payload,
  });

  if (
    eventType === "checkout.session.completed" ||
    eventType === "payment_intent.succeeded" ||
    eventType === "payment.succeeded"
  ) {
    if (!userId) return jsonResponse({ error: "Missing user_id in webhook metadata" }, 400);

    const { data: plan } = await supabase
      .from("beyond_subscription_plans")
      .select("*")
      .eq("plan_key", planKey)
      .maybeSingle();
    const durationDays = Number(plan?.duration_days ?? 30);

    await supabase.from("beyond_card_transactions").upsert({
      user_id: userId,
      plan_key: planKey,
      provider_key: providerKey,
      external_payment_id: extPaymentId,
      amount: amount > 0 ? amount : Number(plan?.price_usd ?? 5),
      currency,
      status: "SUCCEEDED",
      webhook_payload: dataObj,
      updated_at: new Date().toISOString(),
    }, { onConflict: "external_payment_id" });

    await grantSubscriptionDuration(supabase, {
      userId,
      planKey,
      durationDays,
      source: "CARD",
      paidAmount: amount > 0 ? amount : Number(plan?.price_usd ?? 5),
      currency,
      isPaidQualifying: Number(plan?.duration_months ?? 1) >= 1,
      notes: `Card payment ${extPaymentId}`,
    });

    await processQualifyingPurchaseReferral(supabase, userId, planKey, extPaymentId);

    await dispatchPushToUsers(supabase, {
      userIds: [userId],
      categoryKey: "payment",
      dedupePrefix: `card_ok_${extPaymentId}`,
      title: "Premium Activated!",
      body: `Your ${plan?.title ?? planKey} subscription is now active.`,
      deepLinkType: "PROFILE_SUBSCRIPTION",
      deepLinkId: "active",
      bypassPreferences: true,
    });

    return jsonResponse({ ok: true, action: "ACTIVATED" });
  }

  if (
    eventType === "charge.refunded" ||
    eventType === "charge.dispute.created" ||
    eventType === "payment.refunded"
  ) {
    await supabase
      .from("beyond_card_transactions")
      .update({ status: "REFUNDED", updated_at: new Date().toISOString() })
      .eq("external_payment_id", extPaymentId);

    if (userId) {
      await supabase
        .from("beyond_user_subscriptions")
        .update({
          status: "REVOKED",
          cancelled_at: new Date().toISOString(),
          notes: `Revoked due to ${eventType}`,
        })
        .eq("user_id", userId)
        .eq("source", "CARD")
        .in("status", ["ACTIVE"]);

      // Reverse any unapplied referral rewards linked to this payment
      const { data: ref } = await supabase
        .from("beyond_referrals")
        .select("id")
        .eq("qualifying_payment_id", extPaymentId)
        .maybeSingle();
      if (ref) {
        await supabase
          .from("beyond_referrals")
          .update({
            status: "REVERSED",
            fraud_reason: `Reversed after ${eventType}`,
            reversed_at: new Date().toISOString(),
          })
          .eq("id", ref.id);
        await supabase
          .from("beyond_referral_rewards")
          .update({ status: "REVERSED" })
          .eq("referral_id", ref.id)
          .eq("status", "AVAILABLE");
      }
    }

    return jsonResponse({ ok: true, action: "REVERSED" });
  }

  return jsonResponse({ ok: true, action: "IGNORED_EVENT_TYPE" });
});
