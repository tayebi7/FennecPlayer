-- جلسات الربط المؤقتة (5 دقائق). لا تُخزَّن الرموز نفسها، بل تجزئتها فقط.
create table if not exists public.remote_sessions (
  id uuid primary key default gen_random_uuid(),
  code_hash text not null unique,
  device_token_hash text not null,
  status text not null default 'waiting'
    check (status in ('waiting','pending','consumed','rejected','expired')),
  request_id uuid,
  expires_at timestamptz not null,
  created_at timestamptz not null default now()
);
create index if not exists remote_sessions_device_idx on public.remote_sessions(device_token_hash);
create index if not exists remote_sessions_expires_idx on public.remote_sessions(expires_at);

-- بيانات القائمة مشفّرة AES-256-GCM داخل الدالة قبل التخزين.
create table if not exists public.remote_playlists (
  session_id uuid primary key references public.remote_sessions(id) on delete cascade,
  encrypted_payload text not null,
  created_at timestamptz not null default now()
);

-- RLS مفعّل بدون أي سياسة = لا وصول للعميل (anon/authenticated) إطلاقاً.
-- الوصول فقط عبر Edge Functions بمفتاح service role داخل الخادم.
alter table public.remote_sessions enable row level security;
alter table public.remote_playlists enable row level security;
revoke all on public.remote_sessions from anon, authenticated;
revoke all on public.remote_playlists from anon, authenticated;

-- حذف الجلسات المنتهية (تُستدعى من create-session).
create or replace function public.purge_remote_sessions() returns void
language sql security definer set search_path = public as $$
  delete from public.remote_sessions where expires_at < now() - interval '1 hour';
$$;
revoke all on function public.purge_remote_sessions() from public, anon, authenticated;
