-- Kiro's public anime catalog. Anyone may read; only the sync job (secret key) may write. Never stream links.
create table public.catalog (
  id integer primary key check (id > 0),
  id_mal integer not null default 0,
  title_romaji text not null default '',
  title_english text not null default '',
  title_native text not null default '',
  format text not null default '',
  status text not null default '',
  episodes integer not null default 0,
  season text not null default '',
  season_year integer not null default 0,
  genres text[] not null default '{}',
  average_score integer not null default 0,
  popularity integer not null default 0,
  description text not null default '',
  cover_large text not null default '',
  cover_extra_large text not null default '',
  cover_color text not null default '',
  banner_image text not null default '',
  studios text[] not null default '{}',
  next_airing jsonb,
  latest_episode integer not null default 0,
  tmdb_id integer,
  tmdb_type text,
  logo_url text not null default '',
  poster_url text not null default '',
  card_poster_url text not null default '',
  textless_card_url text not null default '',
  rating real not null default 0,
  certification text not null default '',
  tmdb_has_logo boolean not null default false,
  tmdb_checked_at bigint not null default 0,
  added_at timestamptz not null default now(),
  fetched_at timestamptz not null default now()
);
create index catalog_tmdb_due on public.catalog (tmdb_checked_at);

create table public.catalog_sections (
  key text primary key,
  items jsonb not null,
  updated_at timestamptz not null default now()
);

create table public.catalog_feed (
  key text primary key,
  ids integer[] not null,
  updated_at timestamptz not null default now()
);

create table public.catalog_meta (
  key text primary key,
  cursor_page integer not null default 1,
  last_run timestamptz,
  last_added integer not null default 0,
  last_written integer not null default 0,
  last_requests integer not null default 0,
  last_error text not null default '',
  rate_limited boolean not null default false,
  doc_count integer not null default 0,
  lock_until bigint not null default 0
);

alter table public.catalog enable row level security;
alter table public.catalog_sections enable row level security;
alter table public.catalog_feed enable row level security;
alter table public.catalog_meta enable row level security;

create policy "anyone reads catalog" on public.catalog for select to anon, authenticated using (true);
create policy "anyone reads sections" on public.catalog_sections for select to anon, authenticated using (true);
create policy "anyone reads feed" on public.catalog_feed for select to anon, authenticated using (true);
create policy "anyone reads sync status" on public.catalog_meta for select to anon, authenticated using (true);

revoke all on public.catalog, public.catalog_sections, public.catalog_feed, public.catalog_meta from anon, authenticated;
grant select on public.catalog, public.catalog_sections, public.catalog_feed, public.catalog_meta to anon, authenticated;
grant all on public.catalog, public.catalog_sections, public.catalog_feed, public.catalog_meta to service_role;

alter publication supabase_realtime add table public.catalog_sections;
