-- Beyond Business Control Centre, Subscriptions, Bankily Payments, Referrals, RBAC & Automated Notifications
-- Additive, non-destructive migration preserving all existing IPTV & Football tables.

create extension if not exists pgcrypto;

-- 1. Core Users Table (keyed by Firebase UID)
create table if not exists public.beyond_users (
  user_id text primary key,
  email text unique,
  display_name text,
  handle text,
  avatar_url text,
  country_code text not null default 'US',
  timezone text not null default 'UTC',
  account_status text not null default 'ACTIVE' check (account_status in ('ACTIVE', 'SUSPENDED')),
  suspension_reason text,
  referral_code text unique not null,
  referred_by_user_id text references public.beyond_users(user_id) on delete set null,
  last_active_at timestamptz not null default now(),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists idx_beyond_users_email on public.beyond_users (lower(email));
create index if not exists idx_beyond_users_status on public.beyond_users (account_status);
create index if not exists idx_beyond_users_ref_code on public.beyond_users (referral_code);

-- 2. Admin Roles & Granular RBAC Permissions
create table if not exists public.beyond_admin_roles (
  id uuid primary key default gen_random_uuid(),
  user_id text,
  email text unique not null,
  role_name text not null check (
    role_name in (
      'OWNER',
      'PAYMENT_REVIEWER',
      'NOTIFICATION_MANAGER',
      'CUSTOMER_SUPPORT',
      'SUBSCRIPTION_MANAGER',
      'ANALYTICS_VIEWER',
      'CUSTOM'
    )
  ),
  permissions jsonb not null default '{}'::jsonb,
  is_active boolean not null default true,
  assigned_by text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

insert into public.beyond_admin_roles (email, role_name, permissions, is_active, assigned_by)
values (
  'salemmoustapha18@gmail.com',
  'OWNER',
  '{
    "overview": true,
    "users": true,
    "subscriptions": true,
    "plans": true,
    "payments": true,
    "referrals": true,
    "codes": true,
    "features": true,
    "notifications": true,
    "global_config": true,
    "app_versions": true,
    "roles": true,
    "audit_logs": true
  }'::jsonb,
  true,
  'system_bootstrap'
)
on conflict (email) do update
  set role_name = 'OWNER',
      is_active = true,
      permissions = excluded.permissions,
      updated_at = now();

-- 3. Subscription Plans & Regional Pricing
create table if not exists public.beyond_subscription_plans (
  plan_key text primary key,
  title text not null,
  duration_months integer not null check (duration_months > 0),
  duration_days integer not null check (duration_days > 0),
  price_usd numeric(10, 2) not null check (price_usd >= 0),
  price_mru numeric(10, 2) not null check (price_mru >= 0),
  discount_percent numeric(5, 2) not null default 0 check (discount_percent >= 0 and discount_percent <= 100),
  promo_label text,
  trial_days integer not null default 0 check (trial_days >= 0),
  is_active boolean not null default true,
  sort_order integer not null default 0,
  updated_at timestamptz not null default now()
);

insert into public.beyond_subscription_plans (
  plan_key, title, duration_months, duration_days, price_usd, price_mru, discount_percent, promo_label, sort_order
) values
  ('1_month',  '1 Month Premium',   1,  30,  5.00,  150.00, 0, null, 1),
  ('3_months', '3 Months Premium',  3,  90, 13.00,  400.00, 13, 'Save 13%', 2),
  ('6_months', '6 Months Premium',  6, 180, 25.00,  750.00, 17, 'Popular', 3),
  ('12_months','12 Months Premium',12, 365, 50.00, 1200.00, 33, 'Best Value', 4)
on conflict (plan_key) do nothing;

create table if not exists public.beyond_regional_pricing (
  id uuid primary key default gen_random_uuid(),
  country_code text not null,
  currency_code text not null,
  plan_key text not null references public.beyond_subscription_plans(plan_key) on delete cascade,
  amount numeric(10, 2) not null check (amount >= 0),
  is_active boolean not null default true,
  updated_at timestamptz not null default now(),
  unique (country_code, plan_key)
);

insert into public.beyond_regional_pricing (country_code, currency_code, plan_key, amount) values
  ('MR', 'MRU', '1_month',  150.00),
  ('MR', 'MRU', '3_months', 400.00),
  ('MR', 'MRU', '6_months', 750.00),
  ('MR', 'MRU', '12_months',1200.00)
on conflict (country_code, plan_key) do nothing;

-- 4. User Subscriptions
create table if not exists public.beyond_user_subscriptions (
  id uuid primary key default gen_random_uuid(),
  user_id text not null references public.beyond_users(user_id) on delete cascade,
  plan_key text not null,
  status text not null default 'ACTIVE' check (status in ('ACTIVE', 'EXPIRED', 'CANCELLED', 'TRIAL', 'REVOKED')),
  source text not null check (source in ('BANKILY', 'CARD', 'REDEMPTION_CODE', 'REFERRAL_REWARD', 'ADMIN_MANUAL', 'TRIAL')),
  paid_amount numeric(10, 2) not null default 0,
  currency text not null default 'USD',
  is_paid_qualifying boolean not null default false,
  starts_at timestamptz not null default now(),
  expires_at timestamptz not null,
  cancelled_at timestamptz,
  notes text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists idx_beyond_subs_user_expires on public.beyond_user_subscriptions (user_id, status, expires_at desc);

-- 5. Feature Permissions & Per-User Overrides
create table if not exists public.beyond_feature_permissions (
  feature_key text primary key,
  label text not null,
  description text,
  access_tier text not null default 'FREE' check (access_tier in ('FREE', 'PREMIUM', 'DISABLED', 'ADMIN_ONLY')),
  is_globally_enabled boolean not null default true,
  rollout_percent integer not null default 100 check (rollout_percent >= 0 and rollout_percent <= 100),
  updated_at timestamptz not null default now()
);

insert into public.beyond_feature_permissions (feature_key, label, description, access_tier, is_globally_enabled) values
  ('offline_downloads',      'Offline Downloads',             'Download movies and episodes to phone storage',                'PREMIUM', true),
  ('batch_downloads',        'Batch Season Downloads',        'Queue full seasons for background downloading',                'PREMIUM', true),
  ('4k_hdr_streams',         '4K & Ultra HD Streams',         'Unlock highest bitrate playback sources',                      'PREMIUM', true),
  ('live_match_alerts',      'Live Match Goal & Card Alerts', 'Real-time push alerts for goals, red cards & full-time',       'FREE',    true),
  ('verified_highlights',    'Verified Match Highlights',     'Automatic highlights clips in match details',                  'FREE',    true),
  ('tv_remote_audio_bridge', 'TV Remote Audio Bridge',        'Stream TV audio to phone & Bluetooth headphones',              'FREE',    true),
  ('multi_device_sync',      'Cloud Library & Multi-Device',  'Sync watchlist, ratings & progress across devices',            'FREE',    true),
  ('manga_offline_cache',    'Manga Chapter Caching',         'Keep recent chapters ready offline',                           'FREE',    true),
  ('ad_free_experience',     'Clean Zero-Promo Experience',   'Hide promotional upgrade banners across Beyond',               'PREMIUM', true)
on conflict (feature_key) do nothing;

create table if not exists public.beyond_user_feature_overrides (
  id uuid primary key default gen_random_uuid(),
  user_id text not null references public.beyond_users(user_id) on delete cascade,
  feature_key text not null references public.beyond_feature_permissions(feature_key) on delete cascade,
  granted boolean not null,
  reason text,
  granted_by text,
  expires_at timestamptz,
  updated_at timestamptz not null default now(),
  unique (user_id, feature_key)
);

-- 6. Bankily Payments (Mauritania) & Proof Storage Bucket
create table if not exists public.beyond_bankily_payments (
  id uuid primary key default gen_random_uuid(),
  user_id text not null references public.beyond_users(user_id) on delete cascade,
  plan_key text not null,
  country_code text not null default 'MR',
  amount_expected numeric(10, 2) not null,
  currency text not null default 'MRU',
  reference_code text unique not null,
  sender_phone text,
  transaction_reference text,
  screenshot_path text,
  screenshot_url text,
  activation_mode text not null default 'DIRECT' check (activation_mode in ('DIRECT', 'CODE')),
  status text not null default 'PENDING' check (status in ('PENDING', 'NEEDS_MORE_PROOF', 'APPROVED', 'REJECTED')),
  admin_note text,
  generated_code text,
  whatsapp_forwarded boolean not null default false,
  reviewed_by text,
  reviewed_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists idx_beyond_bankily_status on public.beyond_bankily_payments (status, created_at desc);

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values (
  'payment-proofs',
  'payment-proofs',
  false,
  5242880,
  array['image/jpeg', 'image/png', 'image/webp']
)
on conflict (id) do nothing;

-- 7. Card Payment Providers & Webhook Verification
create table if not exists public.beyond_card_payment_providers (
  provider_key text primary key,
  display_name text not null,
  is_enabled boolean not null default false,
  mode text not null default 'TEST' check (mode in ('TEST', 'LIVE')),
  checkout_url_template text,
  supported_currencies jsonb not null default '["USD","EUR"]'::jsonb,
  updated_at timestamptz not null default now()
);

insert into public.beyond_card_payment_providers (provider_key, display_name, is_enabled, mode) values
  ('stripe', 'Stripe Checkout', false, 'TEST')
on conflict (provider_key) do nothing;

create table if not exists public.beyond_card_transactions (
  id uuid primary key default gen_random_uuid(),
  user_id text not null references public.beyond_users(user_id) on delete cascade,
  plan_key text not null,
  provider_key text not null,
  external_payment_id text unique not null,
  amount numeric(10, 2) not null,
  currency text not null default 'USD',
  status text not null default 'PENDING' check (status in ('PENDING', 'SUCCEEDED', 'FAILED', 'REFUNDED', 'DISPUTED')),
  webhook_payload jsonb not null default '{}'::jsonb,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.beyond_payment_webhooks (
  event_id text primary key,
  provider_key text not null,
  event_type text not null,
  signature_verified boolean not null default false,
  processed_at timestamptz not null default now(),
  raw_payload jsonb not null default '{}'::jsonb
);

-- 8. Unique Premium Redemption Codes
create table if not exists public.beyond_redemption_codes (
  code text primary key,
  plan_key text not null,
  duration_days integer not null check (duration_days > 0),
  code_type text not null default 'PROMO' check (code_type in ('PROMO', 'PAYMENT_APPROVED', 'CAMPAIGN', 'ADMIN_GIFT')),
  max_uses integer not null default 1 check (max_uses = 1),
  uses_count integer not null default 0,
  is_revoked boolean not null default false,
  expires_at timestamptz,
  linked_payment_id uuid references public.beyond_bankily_payments(id) on delete set null,
  campaign_name text,
  created_by text,
  redeemed_by_user_id text references public.beyond_users(user_id) on delete set null,
  redeemed_at timestamptz,
  created_at timestamptz not null default now()
);

create table if not exists public.beyond_redemption_history (
  id uuid primary key default gen_random_uuid(),
  code text not null references public.beyond_redemption_codes(code) on delete cascade,
  user_id text not null references public.beyond_users(user_id) on delete cascade,
  plan_key text not null,
  redeemed_at timestamptz not null default now()
);

-- 9. Referral Configuration, Tracking & Rewards
create table if not exists public.beyond_referral_config (
  plan_key text primary key,
  inviter_reward_type text not null check (inviter_reward_type in ('MILESTONE_FREE_MONTH', 'PERCENT_DISCOUNT', 'FREE_MONTHS')),
  inviter_reward_value numeric(10, 2) not null,
  milestone_threshold integer not null default 1 check (milestone_threshold >= 1),
  invited_discount_percent numeric(5, 2) not null default 0 check (invited_discount_percent >= 0 and invited_discount_percent <= 100),
  invited_bonus_days integer not null default 0 check (invited_bonus_days >= 0),
  is_active boolean not null default true,
  updated_at timestamptz not null default now()
);

insert into public.beyond_referral_config (
  plan_key, inviter_reward_type, inviter_reward_value, milestone_threshold, invited_discount_percent, invited_bonus_days
) values
  ('1_month',  'MILESTONE_FREE_MONTH', 30, 3, 10, 3),
  ('3_months', 'PERCENT_DISCOUNT',     50, 1, 10, 5),
  ('6_months', 'FREE_MONTHS',           2, 1, 15, 7),
  ('12_months','FREE_MONTHS',           3, 1, 20, 14)
on conflict (plan_key) do nothing;

create table if not exists public.beyond_referrals (
  id uuid primary key default gen_random_uuid(),
  inviter_user_id text not null references public.beyond_users(user_id) on delete cascade,
  invited_user_id text unique not null references public.beyond_users(user_id) on delete cascade,
  referral_code_used text not null,
  qualifying_plan_key text,
  qualifying_payment_id text,
  status text not null default 'PENDING' check (status in ('PENDING', 'QUALIFIED', 'REWARDED', 'REVERSED', 'FLAGGED_FRAUD')),
  fraud_reason text,
  qualified_at timestamptz,
  reversed_at timestamptz,
  created_at timestamptz not null default now(),
  check (inviter_user_id <> invited_user_id)
);

create table if not exists public.beyond_referral_rewards (
  id uuid primary key default gen_random_uuid(),
  user_id text not null references public.beyond_users(user_id) on delete cascade,
  referral_id uuid references public.beyond_referrals(id) on delete set null,
  reward_type text not null,
  reward_value numeric(10, 2) not null,
  plan_key text not null,
  status text not null default 'AVAILABLE' check (status in ('AVAILABLE', 'APPLIED', 'REVERSED', 'EXPIRED')),
  created_at timestamptz not null default now(),
  applied_at timestamptz
);

-- 10. Global Config, Announcements & App Version Policies
create table if not exists public.beyond_global_config (
  id text primary key default 'default',
  maintenance_mode boolean not null default false,
  maintenance_message text not null default 'Beyond is performing scheduled maintenance. Please check back shortly.',
  bankily_enabled boolean not null default true,
  bankily_phone text not null default '26749039',
  bankily_account_name text not null default 'Beyond / Spoiled Team',
  bankily_instructions text not null default 'Send the exact MRU amount via Bankily to 26749039 with your Beyond reference code in the note, then upload your receipt screenshot below.',
  whatsapp_number text not null default '+22226749039',
  whatsapp_business_enabled boolean not null default false,
  card_payments_enabled boolean not null default false,
  referrals_enabled boolean not null default true,
  promo_banner_enabled boolean not null default false,
  promo_banner_title text not null default '',
  promo_banner_subtitle text not null default '',
  sections_config jsonb not null default '{
    "live_tv": true,
    "football": true,
    "movies": true,
    "anime": true,
    "manga": true,
    "downloads": true,
    "smart_remote": true
  }'::jsonb,
  updated_at timestamptz not null default now()
);

insert into public.beyond_global_config (id) values ('default') on conflict (id) do nothing;

create table if not exists public.beyond_announcements (
  id uuid primary key default gen_random_uuid(),
  title text not null,
  body text not null,
  cta_label text,
  cta_route text,
  target_tier text not null default 'ALL' check (target_tier in ('ALL', 'FREE', 'PREMIUM')),
  is_active boolean not null default true,
  starts_at timestamptz,
  ends_at timestamptz,
  created_by text,
  created_at timestamptz not null default now()
);

create table if not exists public.beyond_app_version_policies (
  platform text primary key default 'android',
  min_supported_version_code integer not null default 1,
  min_supported_version_name text not null default '1.0',
  latest_version_code integer not null default 1,
  latest_version_name text not null default '1.0',
  update_title text not null default 'Update Available',
  update_notes text not null default 'A newer version of Beyond is available with improved stability and features.',
  download_url text,
  force_update boolean not null default false,
  updated_at timestamptz not null default now()
);

insert into public.beyond_app_version_policies (platform) values ('android') on conflict (platform) do nothing;

-- 11. Automated Notifications, Preferences, Follows, Device Tokens & History
create table if not exists public.beyond_notification_preferences (
  user_id text primary key references public.beyond_users(user_id) on delete cascade,
  push_enabled boolean not null default true,
  new_movies boolean not null default true,
  new_tv_shows boolean not null default true,
  personalized_recs boolean not null default true,
  match_reminders boolean not null default true,
  reminder_minutes_before integer not null default 45 check (reminder_minutes_before between 5 and 240),
  morning_schedule boolean not null default true,
  morning_hour_local integer not null default 9 check (morning_hour_local between 5 and 12),
  lineup_alerts boolean not null default true,
  highlights_alerts boolean not null default true,
  live_goals_cards boolean not null default false,
  live_halftime_fulltime boolean not null default false,
  quiet_hours_enabled boolean not null default false,
  quiet_start_hour integer not null default 23 check (quiet_start_hour between 0 and 23),
  quiet_end_hour integer not null default 7 check (quiet_end_hour between 0 and 23),
  daily_cap integer not null default 10 check (daily_cap between 1 and 50),
  timezone text not null default 'UTC',
  updated_at timestamptz not null default now()
);

create table if not exists public.beyond_user_follows (
  id uuid primary key default gen_random_uuid(),
  user_id text not null references public.beyond_users(user_id) on delete cascade,
  follow_type text not null check (follow_type in ('TEAM', 'COMPETITION', 'MATCH', 'MEDIA')),
  entity_id text not null,
  entity_name text not null,
  created_at timestamptz not null default now(),
  unique (user_id, follow_type, entity_id)
);

create table if not exists public.beyond_device_tokens (
  id uuid primary key default gen_random_uuid(),
  user_id text not null references public.beyond_users(user_id) on delete cascade,
  fcm_token text unique not null,
  platform text not null default 'android',
  app_version_code integer,
  timezone text not null default 'UTC',
  is_active boolean not null default true,
  last_seen_at timestamptz not null default now(),
  created_at timestamptz not null default now()
);

create index if not exists idx_beyond_device_tokens_user on public.beyond_device_tokens (user_id, is_active);

create table if not exists public.beyond_notification_automation_config (
  category_key text primary key,
  label text not null,
  is_enabled boolean not null default true,
  default_lead_minutes integer not null default 45,
  max_per_day integer not null default 3,
  cooldown_minutes integer not null default 60,
  updated_at timestamptz not null default now()
);

insert into public.beyond_notification_automation_config (category_key, label, is_enabled, default_lead_minutes, max_per_day, cooldown_minutes) values
  ('new_movies',      'New Movies Released',           true, 0,  2, 180),
  ('new_tv_shows',    'New TV Shows & Episodes',       true, 0,  3, 120),
  ('recommendations', 'Personalized Recommendations',  true, 0,  1, 720),
  ('match_reminders', 'Pre-Match Kickoff Reminders',   true, 45, 8,  15),
  ('morning_schedule','Morning Matchday Schedule',     true, 0,  1, 1200),
  ('lineups',         'Confirmed Starting Lineups',    true, 0,  6,  20),
  ('highlights',      'Verified Match Highlights',     true, 0,  6,  20),
  ('live_events',     'Optional Live Match Events',    true, 0, 15,   1)
on conflict (category_key) do nothing;

create table if not exists public.beyond_notification_campaigns (
  id uuid primary key default gen_random_uuid(),
  title text not null,
  body text not null,
  target_audience text not null default 'ALL' check (target_audience in ('ALL', 'FREE', 'PREMIUM', 'FOLLOWERS', 'USER')),
  target_user_id text,
  deep_link_type text not null default 'HOME',
  deep_link_id text,
  scheduled_for timestamptz,
  status text not null default 'DRAFT' check (status in ('DRAFT', 'SCHEDULED', 'SENT', 'CANCELLED')),
  sent_count integer not null default 0,
  failed_count integer not null default 0,
  created_by text,
  created_at timestamptz not null default now(),
  sent_at timestamptz
);

create table if not exists public.beyond_notification_history (
  id uuid primary key default gen_random_uuid(),
  user_id text not null references public.beyond_users(user_id) on delete cascade,
  category_key text not null,
  dedupe_key text not null,
  title text not null,
  body text not null,
  deep_link_type text,
  deep_link_id text,
  status text not null default 'SENT',
  fcm_message_id text,
  sent_at timestamptz not null default now(),
  unique (user_id, dedupe_key)
);

-- 12. Admin & System Audit Logs
create table if not exists public.beyond_audit_logs (
  id uuid primary key default gen_random_uuid(),
  actor_user_id text,
  actor_email text,
  actor_role text,
  action text not null,
  target_type text,
  target_id text,
  details jsonb not null default '{}'::jsonb,
  created_at timestamptz not null default now()
);

create index if not exists idx_beyond_audit_created on public.beyond_audit_logs (created_at desc);

-- ============================================================================
-- Atomic SQL Helpers (run cleanly via service_role / Edge Functions)
-- ============================================================================

create or replace function public.beyond_redeem_code_atomic(
  p_code text,
  p_user_id text
) returns jsonb
language plpgsql
security definer
as $$
declare
  v_code public.beyond_redemption_codes%rowtype;
  v_now timestamptz := now();
  v_current_expiry timestamptz;
  v_start_at timestamptz;
  v_new_expiry timestamptz;
  v_sub_id uuid;
begin
  select * into v_code
  from public.beyond_redemption_codes
  where upper(code) = upper(trim(p_code))
  for update;

  if not found then
    return jsonb_build_object('ok', false, 'error', 'Invalid redemption code');
  end if;

  if v_code.is_revoked then
    return jsonb_build_object('ok', false, 'error', 'This code has been revoked');
  end if;

  if v_code.expires_at is not null and v_code.expires_at <= v_now then
    return jsonb_build_object('ok', false, 'error', 'This code has expired');
  end if;

  if v_code.uses_count >= v_code.max_uses or v_code.redeemed_by_user_id is not null then
    return jsonb_build_object('ok', false, 'error', 'This code has already been redeemed');
  end if;

  select max(expires_at) into v_current_expiry
  from public.beyond_user_subscriptions
  where user_id = p_user_id
    and status in ('ACTIVE', 'TRIAL')
    and expires_at > v_now;

  v_start_at := greatest(coalesce(v_current_expiry, v_now), v_now);
  v_new_expiry := v_start_at + make_interval(days => v_code.duration_days);

  update public.beyond_redemption_codes
  set uses_count = uses_count + 1,
      redeemed_by_user_id = p_user_id,
      redeemed_at = v_now
  where code = v_code.code;

  insert into public.beyond_redemption_history (code, user_id, plan_key, redeemed_at)
  values (v_code.code, p_user_id, v_code.plan_key, v_now);

  insert into public.beyond_user_subscriptions (
    user_id, plan_key, status, source, paid_amount, currency, is_paid_qualifying, starts_at, expires_at, notes
  ) values (
    p_user_id,
    v_code.plan_key,
    'ACTIVE',
    'REDEMPTION_CODE',
    0,
    'USD',
    (v_code.code_type = 'PAYMENT_APPROVED'),
    v_start_at,
    v_new_expiry,
    'Redeemed code ' || v_code.code
  )
  returning id into v_sub_id;

  return jsonb_build_object(
    'ok', true,
    'subscription_id', v_sub_id,
    'plan_key', v_code.plan_key,
    'duration_days', v_code.duration_days,
    'expires_at', v_new_expiry,
    'is_paid_qualifying', (v_code.code_type = 'PAYMENT_APPROVED')
  );
end;
$$;

-- ============================================================================
-- Strict Row Level Security (Zero-Trust: Direct client table tampering blocked;
-- authenticated writes & admin actions go through verified Edge Functions)
-- ============================================================================

do $$
declare
  tbl text;
begin
  for tbl in select unnest(array[
    'beyond_users',
    'beyond_admin_roles',
    'beyond_subscription_plans',
    'beyond_regional_pricing',
    'beyond_user_subscriptions',
    'beyond_feature_permissions',
    'beyond_user_feature_overrides',
    'beyond_bankily_payments',
    'beyond_card_payment_providers',
    'beyond_card_transactions',
    'beyond_payment_webhooks',
    'beyond_redemption_codes',
    'beyond_redemption_history',
    'beyond_referral_config',
    'beyond_referrals',
    'beyond_referral_rewards',
    'beyond_global_config',
    'beyond_announcements',
    'beyond_app_version_policies',
    'beyond_notification_preferences',
    'beyond_user_follows',
    'beyond_device_tokens',
    'beyond_notification_automation_config',
    'beyond_notification_campaigns',
    'beyond_notification_history',
    'beyond_audit_logs'
  ]) loop
    execute format('alter table public.%I enable row level security;', tbl);
  end loop;
end $$;

-- Safe read-only public catalog policies (non-sensitive pricing, feature tiers, global maintenance/version notice)
drop policy if exists "beyond_plans_public_read" on public.beyond_subscription_plans;
create policy "beyond_plans_public_read"
  on public.beyond_subscription_plans for select
  to anon, authenticated
  using (is_active = true);

drop policy if exists "beyond_regional_public_read" on public.beyond_regional_pricing;
create policy "beyond_regional_public_read"
  on public.beyond_regional_pricing for select
  to anon, authenticated
  using (is_active = true);

drop policy if exists "beyond_features_public_read" on public.beyond_feature_permissions;
create policy "beyond_features_public_read"
  on public.beyond_feature_permissions for select
  to anon, authenticated
  using (true);

drop policy if exists "beyond_global_config_public_read" on public.beyond_global_config;
create policy "beyond_global_config_public_read"
  on public.beyond_global_config for select
  to anon, authenticated
  using (true);

drop policy if exists "beyond_version_policy_public_read" on public.beyond_app_version_policies;
create policy "beyond_version_policy_public_read"
  on public.beyond_app_version_policies for select
  to anon, authenticated
  using (true);

-- All sensitive tables (users, admin roles, subscriptions, payments, codes, referrals, audit logs, tokens)
-- intentionally have NO anon/authenticated select/insert/update/delete policies and are accessed
-- exclusively via verified Edge Functions using service_role!
