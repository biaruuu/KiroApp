create table if not exists public.anime_schedule_cache (
  key text primary key,
  data jsonb not null,
  fetched_at timestamptz not null default now()
);
alter table public.anime_schedule_cache enable row level security;
revoke all on public.anime_schedule_cache from anon, authenticated;
