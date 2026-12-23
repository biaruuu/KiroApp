-- Likes and dislikes per episode. Only the episode-vote function (service role) touches the table.
create table public.episode_votes (
  anime_id integer not null check (anime_id > 0),
  episode integer not null check (episode > 0),
  voter text not null check (length(voter) = 64),
  vote smallint not null check (vote in (-1, 1)),
  updated_at timestamptz not null default now(),
  primary key (anime_id, episode, voter)
);
create index episode_votes_voter on public.episode_votes (voter);
alter table public.episode_votes enable row level security;
revoke all on public.episode_votes from anon, authenticated;

-- Apps may read the two numbers for an episode, never the rows.
create function public.episode_totals(p_anime integer, p_episode integer)
returns table (likes bigint, dislikes bigint)
language sql stable security definer set search_path = ''
as $$
  select count(*) filter (where v.vote = 1), count(*) filter (where v.vote = -1)
  from public.episode_votes v
  where v.anime_id = p_anime and v.episode = p_episode
$$;
revoke all on function public.episode_totals(integer, integer) from public;
grant execute on function public.episode_totals(integer, integer) to anon, authenticated;
