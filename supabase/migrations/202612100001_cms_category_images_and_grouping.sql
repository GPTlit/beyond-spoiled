-- Add public image_url column on beyond_channel_categories and public Storage bucket for admin-uploaded category/channel media.

alter table if exists public.beyond_channel_categories
  add column if not exists image_url text not null default '';

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values (
  'cms-media',
  'cms-media',
  true,
  5242880,
  array['image/jpeg', 'image/png', 'image/webp']
)
on conflict (id) do update
set public = excluded.public,
    file_size_limit = excluded.file_size_limit,
    allowed_mime_types = excluded.allowed_mime_types;

drop policy if exists "Public read access for cms-media" on storage.objects;
create policy "Public read access for cms-media"
  on storage.objects
  for select
  using (bucket_id = 'cms-media');

-- Ensure standard brand & genre categories exist for channel similarity grouping
insert into public.beyond_channel_categories (slug, name, display_order, is_enabled, icon_name)
values
  ('bein-sports', 'beIN SPORTS', 1, true, 'sports'),
  ('ssc', 'SSC', 2, true, 'sports'),
  ('mbc', 'MBC', 3, true, 'tv'),
  ('alkass', 'Alkass', 4, true, 'sports'),
  ('ad-sports', 'AD Sports', 5, true, 'sports'),
  ('al-jazeera', 'Al Jazeera', 6, true, 'newspaper'),
  ('osn', 'OSN', 7, true, 'movie'),
  ('rotana', 'Rotana', 8, true, 'movie'),
  ('sky-sports', 'Sky Sports', 9, true, 'sports'),
  ('arabic-sports', 'Arabic Sports', 10, true, 'sports'),
  ('international-sports', 'International Sports', 11, true, 'sports'),
  ('news', 'News', 12, true, 'newspaper'),
  ('kids', 'Kids', 13, true, 'child'),
  ('entertainment', 'Entertainment', 14, true, 'movie')
on conflict (slug) do nothing;
