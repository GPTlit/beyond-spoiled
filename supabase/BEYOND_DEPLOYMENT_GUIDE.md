# Beyond Backend Deployment & Secret Configuration Guide

This directory contains the Supabase database migrations and Edge Functions powering Beyond's Owner Control Centre, Subscriptions, Bankily Payments, Redemption Codes, Referral Program, RBAC Permissions, and Automated Push Notifications.

## 1. Database Migration

Push the migration to your Supabase project:

```bash
supabase db push
```

Migration files (applied in order by `supabase db push`):
- `supabase/migrations/202612050001_beyond_business_control_center.sql`
- `supabase/migrations/202612050002_owner_and_mauritanian_bank_methods.sql`

This creates and updates all required tables (`beyond_users`, `beyond_admin_roles`, `beyond_subscription_plans`, `beyond_regional_pricing`, `beyond_user_subscriptions`, `beyond_feature_permissions`, `beyond_user_feature_overrides`, `beyond_bankily_payments`, `beyond_card_payment_providers`, `beyond_card_transactions`, `beyond_payment_webhooks`, `beyond_redemption_codes`, `beyond_redemption_history`, `beyond_referral_config`, `beyond_referrals`, `beyond_referral_rewards`, `beyond_global_config`, `beyond_announcements`, `beyond_app_version_policies`, `beyond_notification_preferences`, `beyond_user_follows`, `beyond_device_tokens`, `beyond_notification_automation_config`, `beyond_notification_campaigns`, `beyond_notification_history`, `beyond_audit_logs`), the private `payment-proofs` storage bucket, initial plan pricing (`$5/$13/$25/$50` USD and `150/400/750/1200` MRU), owner bootstrap (`salemmoustapha15@gmail.com` and `salemmoustapha18@gmail.com`), all 4 Mauritanian payment methods (`Bankily`, `Sedad`, `Masrivi`, `Bimbank` defaulting to `26749039`), direct admin card link, staff WhatsApp/contact metadata, and strict zero-trust RLS policies.

## 2. Deploy Edge Functions

```bash
supabase functions deploy beyond-client-api
supabase functions deploy beyond-admin-api
supabase functions deploy payment-webhook
supabase functions deploy dispatch-notifications
```

## 3. Configure Supabase Secrets (Never Put These in the Android App)

Set secrets in **Supabase Dashboard -> Project Settings -> Edge Functions -> Secrets** (or via CLI):

| Secret Name | Purpose | Required? |
|---|---|---|
| `FCM_SERVICE_ACCOUNT_JSON` | Full JSON of a Firebase Service Account with Firebase Cloud Messaging Admin access (for FCM HTTP v1 push notifications when the app is closed) | Required for remote push delivery |
| `CRON_SECRET` | Shared secret header (`x-cron-secret`) protecting scheduled cron invocations of `dispatch-notifications`, `sync-football`, etc. | Required for automated cron jobs |
| `CARD_WEBHOOK_SECRET` | Webhook signing secret (e.g. Stripe `whsec_...` or HMAC-SHA256 secret) for verifying `payment-webhook` | Required if enabling card payments |
| `WHATSAPP_ACCESS_TOKEN` | Meta WhatsApp Business Cloud API permanent access token (for automatic Bankily admin alerts) | Optional (app includes direct WhatsApp share fallback) |
| `WHATSAPP_PHONE_NUMBER_ID` | Meta WhatsApp Business Phone Number ID | Optional |
| `WHATSAPP_OWNER_PHONE` | Recipient WhatsApp phone number in international format (e.g. `22226749039`) | Optional |
| `FIREBASE_PROJECT_ID` | Defaults to `gen-lang-client-0438011383` from `google-services.json` | Optional override |

## 4. Scheduled Cron Job for Automated Notifications

Schedule `dispatch-notifications` every **5 minutes** using Supabase Cron (`pg_cron` + `pg_net`) or an external scheduler calling:

- `POST https://<your-project>.supabase.co/functions/v1/dispatch-notifications`
- Header: `x-cron-secret: <YOUR_CRON_SECRET>`

And keep `sync-football` scheduled every **1–5 minutes** during matchdays so pre-match reminders, verified lineups, live goals, and match highlights stay fresh.

## 5. Android App Configuration (Secrets Panel in AI Studio)

In AI Studio's **Secrets** panel (backed by `.env`), set only public client-safe values:
- `SUPABASE_URL`
- `SUPABASE_ANON_KEY`

**Never** place `SUPABASE_SERVICE_ROLE_KEY`, `FCM_SERVICE_ACCOUNT_JSON`, `CARD_WEBHOOK_SECRET`, or `WHATSAPP_ACCESS_TOKEN` in Android `.env` or source files.
