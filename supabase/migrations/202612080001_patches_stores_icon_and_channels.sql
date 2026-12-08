-- Additive migration: Dynamic app branding icon, store download links, and in-app OTA channel/playlist/feature patch configuration.

alter table public.beyond_global_config
  add column if not exists app_icon_url text not null default '',
  add column if not exists store_links_config jsonb not null default '{
    "direct_download_url": "",
    "play_store_url": "",
    "app_store_url": "",
    "app_gallery_url": "",
    "website_url": ""
  }'::jsonb,
  add column if not exists channels_patch_config jsonb not null default '{
    "patch_version": 0,
    "title": "",
    "notes": "",
    "feature_highlights": [],
    "channel_overrides": [],
    "playlists": [],
    "published_at": ""
  }'::jsonb;
