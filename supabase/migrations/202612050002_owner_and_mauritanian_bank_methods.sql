-- Additive migration: Primary Owner bootstrap (salemmoustapha15@gmail.com + salemmoustapha18@gmail.com),
-- Staff WhatsApp/contact metadata, all 4 Mauritanian banking payment methods (Bankily, Sedad, Masrivi, Bimbank),
-- and direct admin-configurable Card Payment Link.

alter table public.beyond_admin_roles
  add column if not exists display_name text,
  add column if not exists whatsapp_number text,
  add column if not exists notes text;

-- Ensure both salemmoustapha15@gmail.com (primary owner) and salemmoustapha18@gmail.com hold verified OWNER access
insert into public.beyond_admin_roles (email, display_name, whatsapp_number, role_name, permissions, is_active, assigned_by)
values (
  'salemmoustapha15@gmail.com',
  'Beyond Owner',
  '+22226749039',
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

insert into public.beyond_admin_roles (email, display_name, whatsapp_number, role_name, permissions, is_active, assigned_by)
values (
  'salemmoustapha18@gmail.com',
  'Beyond Owner',
  '+22226749039',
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

-- Add Mauritanian payment methods JSONB + direct Card Payment Link to global config
alter table public.beyond_global_config
  add column if not exists card_payment_link text not null default '',
  add column if not exists payment_methods_config jsonb not null default '[
    {
      "method_key": "bankily",
      "display_name": "Bankily",
      "phone": "26749039",
      "whatsapp_number": "+22226749039",
      "account_name": "Beyond",
      "instructions": "Transfer the exact amount via Bankily to 26749039, then tap Pay & Send Receipt via WhatsApp.",
      "is_enabled": true
    },
    {
      "method_key": "sedad",
      "display_name": "Sedad",
      "phone": "26749039",
      "whatsapp_number": "+22226749039",
      "account_name": "Beyond",
      "instructions": "Transfer the exact amount via Sedad to 26749039, then tap Pay & Send Receipt via WhatsApp.",
      "is_enabled": true
    },
    {
      "method_key": "masrivi",
      "display_name": "Masrivi",
      "phone": "26749039",
      "whatsapp_number": "+22226749039",
      "account_name": "Beyond",
      "instructions": "Transfer the exact amount via Masrivi to 26749039, then tap Pay & Send Receipt via WhatsApp.",
      "is_enabled": true
    },
    {
      "method_key": "bimbank",
      "display_name": "Bimbank",
      "phone": "26749039",
      "whatsapp_number": "+22226749039",
      "account_name": "Beyond",
      "instructions": "Transfer the exact amount via Bimbank to 26749039, then tap Pay & Send Receipt via WhatsApp.",
      "is_enabled": true
    }
  ]'::jsonb;

-- Track selected Mauritanian banking method & destination phone/WhatsApp on each payment submission
alter table public.beyond_bankily_payments
  add column if not exists payment_method text not null default 'bankily',
  add column if not exists target_phone text,
  add column if not exists target_whatsapp text;

create index if not exists idx_beyond_bankily_method on public.beyond_bankily_payments (payment_method, status, created_at desc);
