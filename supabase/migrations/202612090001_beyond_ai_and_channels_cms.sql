-- Beyond AI Admin Assistant + Managed Channels & Categories CMS
-- Private admin-only tables have RLS enabled with no public policies (service_role Edge Functions only).

alter table if exists public.beyond_global_config
  add column if not exists channels_master_enabled boolean not null default true,
  add column if not exists channels_cms_version integer not null default 1;

create table if not exists public.beyond_ai_providers (
  id uuid primary key default gen_random_uuid(),
  name text not null,
  provider_kind text not null default 'AI_LLM', -- AI_LLM | AI_IMAGE | AI_VOICE | AI_VIDEO | CUSTOM_API_TOOL
  vendor text not null default 'openai_compatible', -- gemini | openai | anthropic | openai_compatible | custom_http
  base_url text not null default '',
  model_id text not null default '',
  auth_type text not null default 'bearer', -- api_key | bearer | custom_header | none
  auth_header_name text not null default 'Authorization',
  encrypted_api_key text not null default '',
  key_last4 text not null default '',
  custom_headers_json jsonb not null default '{}'::jsonb,
  capabilities text[] not null default array['text']::text[],
  task_roles text[] not null default array['general']::text[],
  is_enabled boolean not null default true,
  is_default boolean not null default false,
  is_fallback boolean not null default false,
  last_test_status text not null default 'UNTESTED',
  last_tested_at timestamptz,
  last_test_message text,
  created_by text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.beyond_ai_conversations (
  id uuid primary key default gen_random_uuid(),
  owner_user_id text not null,
  title text not null default 'New Conversation',
  active_provider_id uuid references public.beyond_ai_providers(id) on delete set null,
  active_model text not null default '',
  summary text not null default '',
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists idx_beyond_ai_conversations_owner
  on public.beyond_ai_conversations(owner_user_id, updated_at desc);

create table if not exists public.beyond_ai_messages (
  id uuid primary key default gen_random_uuid(),
  conversation_id uuid not null references public.beyond_ai_conversations(id) on delete cascade,
  role text not null, -- user | assistant | tool
  content text not null default '',
  model_used text,
  provider_name text,
  attachments_json jsonb not null default '[]'::jsonb,
  tool_calls_json jsonb not null default '[]'::jsonb,
  citations_json jsonb not null default '[]'::jsonb,
  generated_images_json jsonb not null default '[]'::jsonb,
  generated_files_json jsonb not null default '[]'::jsonb,
  proposal_ids text[] not null default array[]::text[],
  created_at timestamptz not null default now()
);

create index if not exists idx_beyond_ai_messages_conv_created
  on public.beyond_ai_messages(conversation_id, created_at asc);

create table if not exists public.beyond_ai_memory (
  id uuid primary key default gen_random_uuid(),
  owner_user_id text not null,
  memory_key text not null,
  content text not null,
  scope text not null default 'global', -- global | architecture | preferences | decisions
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique(owner_user_id, memory_key)
);

create table if not exists public.beyond_ai_proposals (
  id uuid primary key default gen_random_uuid(),
  conversation_id uuid references public.beyond_ai_conversations(id) on delete set null,
  message_id uuid,
  created_by_user_id text not null,
  created_by_email text not null,
  action_type text not null,
  title text not null,
  why text not null default '',
  affected_target text not null default '',
  before_config jsonb not null default '{}'::jsonb,
  after_config jsonb not null default '{}'::jsonb,
  evidence jsonb not null default '{}'::jsonb,
  consequences text not null default '',
  proposal_hash text not null,
  status text not null default 'PENDING', -- PENDING | APPROVED | REJECTED | EXECUTED | FAILED
  execution_result jsonb,
  reviewed_by text,
  reviewed_at timestamptz,
  executed_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists idx_beyond_ai_proposals_status
  on public.beyond_ai_proposals(status, created_at desc);

create table if not exists public.beyond_ai_schedules (
  id uuid primary key default gen_random_uuid(),
  owner_user_id text not null,
  task_key text not null unique,
  label text not null,
  schedule_type text not null, -- CHANNEL_HEALTH | BROKEN_REPORT | FOOTBALL_SYNC | SUBSCRIPTION_REPORT | SYSTEM_AUDIT
  interval_minutes integer not null default 360,
  is_enabled boolean not null default true,
  notify_admin boolean not null default true,
  last_run_at timestamptz,
  next_run_at timestamptz not null default now(),
  last_report_json jsonb,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.beyond_channel_categories (
  id uuid primary key default gen_random_uuid(),
  slug text not null unique,
  name text not null,
  display_order integer not null default 0,
  is_enabled boolean not null default true,
  icon_name text not null default 'tv',
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.beyond_managed_channels (
  id uuid primary key default gen_random_uuid(),
  channel_key text not null unique,
  category_id uuid references public.beyond_channel_categories(id) on delete set null,
  name text not null,
  logo_url text not null default '',
  country_code text not null default '',
  language text not null default '',
  is_published boolean not null default true,
  is_enabled boolean not null default true,
  sort_order integer not null default 0,
  active_version integer not null default 1,
  health_status text not null default 'UNVERIFIED',
  last_checked_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists idx_beyond_managed_channels_cat_sort
  on public.beyond_managed_channels(category_id, sort_order asc, name asc);

create table if not exists public.beyond_managed_channel_sources (
  id uuid primary key default gen_random_uuid(),
  channel_id uuid not null references public.beyond_managed_channels(id) on delete cascade,
  label text not null default 'Primary Source',
  stream_url text not null,
  stream_type text not null default 'HLS', -- HLS | DASH | MP4 | AUDIO_VIDEO | HTML_PAGE
  referer text not null default '',
  user_agent text not null default '',
  headers_json jsonb not null default '{}'::jsonb,
  audio_url text not null default '',
  is_enabled boolean not null default true,
  priority_order integer not null default 0,
  health_status text not null default 'UNVERIFIED',
  last_status_code integer,
  last_latency_ms integer,
  last_error text,
  last_checked_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists idx_beyond_managed_channel_sources_ch_order
  on public.beyond_managed_channel_sources(channel_id, priority_order asc);

create table if not exists public.beyond_channel_config_versions (
  id uuid primary key default gen_random_uuid(),
  channel_id uuid not null references public.beyond_managed_channels(id) on delete cascade,
  version_number integer not null,
  snapshot_json jsonb not null,
  changed_by text not null,
  change_reason text not null default '',
  created_at timestamptz not null default now()
);

create table if not exists public.beyond_channel_health_reports (
  id uuid primary key default gen_random_uuid(),
  run_type text not null default 'ON_DEMAND',
  summary_text text not null default '',
  total_checked integer not null default 0,
  working_count integer not null default 0,
  offline_count integer not null default 0,
  unstable_count integer not null default 0,
  changed_count integer not null default 0,
  report_json jsonb not null default '{}'::jsonb,
  created_at timestamptz not null default now()
);

-- Enable RLS across all new admin & CMS tables (access strictly via service_role Edge Functions)
alter table public.beyond_ai_providers enable row level security;
alter table public.beyond_ai_conversations enable row level security;
alter table public.beyond_ai_messages enable row level security;
alter table public.beyond_ai_memory enable row level security;
alter table public.beyond_ai_proposals enable row level security;
alter table public.beyond_ai_schedules enable row level security;
alter table public.beyond_channel_categories enable row level security;
alter table public.beyond_managed_channels enable row level security;
alter table public.beyond_managed_channel_sources enable row level security;
alter table public.beyond_channel_config_versions enable row level security;
alter table public.beyond_channel_health_reports enable row level security;

-- Seed baseline channel category folders
insert into public.beyond_channel_categories (slug, name, display_order, is_enabled, icon_name)
values
  ('bein-sports', 'beIN SPORTS', 1, true, 'sports'),
  ('mbc', 'MBC', 2, true, 'tv'),
  ('arabic-sports', 'Arabic Sports', 3, true, 'sports'),
  ('international-sports', 'International Sports', 4, true, 'sports'),
  ('news', 'News', 5, true, 'newspaper'),
  ('kids', 'Kids', 6, true, 'child'),
  ('entertainment', 'Entertainment', 7, true, 'movie')
on conflict (slug) do nothing;

-- Seed default background monitoring schedule entries (owned by primary owner email/key)
insert into public.beyond_ai_schedules (owner_user_id, task_key, label, schedule_type, interval_minutes, is_enabled, notify_admin)
values
  ('owner_default', 'channel_health_monitor', 'Continuous Channel & Stream Health Check', 'CHANNEL_HEALTH', 180, true, true),
  ('owner_default', 'broken_channels_digest', 'Daily Offline & Unstable Channels Report', 'BROKEN_REPORT', 1440, true, true),
  ('owner_default', 'football_system_audit', 'Football Fixtures & Highlights Sync Audit', 'FOOTBALL_SYNC', 720, false, false)
on conflict (task_key) do nothing;
