-- Additive migration: Strict admin-controlled paywall exceptions (free movies & channels),
-- admin-managed Stremio add-ons config, and custom Mauritanian bank method logos.

alter table public.beyond_global_config
  add column if not exists free_content_config jsonb not null default '{
    "strict_paywall_enabled": true,
    "free_movies": [],
    "free_channels": [],
    "free_sections": []
  }'::jsonb,
  add column if not exists addons_config jsonb not null default '[]'::jsonb;

-- Seed strict paywall feature permissions (only inserted if missing so existing admin choices stay intact)
insert into public.beyond_feature_permissions (feature_key, label, description, access_tier, is_globally_enabled) values
  ('movies_series_playback', 'Movies & Series Playback', 'Watch movies and TV shows inside Beyond', 'PREMIUM', true),
  ('live_tv_playback',       'Live TV & Channels',       'Stream live television and sports channels', 'PREMIUM', true),
  ('anime_playback',         'Anime Streaming',          'Watch anime episodes and series',         'PREMIUM', true)
on conflict (feature_key) do nothing;

-- Ensure existing payment_methods_config entries carry a logo_url property without overwriting admin phones
update public.beyond_global_config
set payment_methods_config = (
  select coalesce(
    jsonb_agg(
      case
        when elem ? 'logo_url' then elem
        else elem || '{"logo_url":""}'::jsonb
      end
    ),
    payment_methods_config
  )
  from jsonb_array_elements(payment_methods_config) as elem
)
where id = 'default'
  and jsonb_typeof(payment_methods_config) = 'array';
