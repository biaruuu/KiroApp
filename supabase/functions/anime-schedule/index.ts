// Sub, dub and raw release times from AnimeSchedule.net (https://animeschedule.net), for the Kiro app.
// The application token stays here as the ANIMESCHEDULE_TOKEN secret. With no parameters it serves
// one cached board; ?ids=1,2 (AniList ids) adds what is known about whole titles. Answers are cached
// and new lookups are capped per minute, so callers cannot run through AnimeSchedule's limit.
// Deployed with verify_jwt off: the data is public.
import { createClient } from "npm:@supabase/supabase-js@2.45.4";

const db = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, {
  auth: { persistSession: false },
});
const cache = () => db.from("anime_schedule_cache");

const API = "https://animeschedule.net/api/v3";
const AIRS = ["raw", "sub", "dub"]; // the app reads the position: 0 raw, 1 sub, 2 dub
const WEEKS = [-3, -2, -1, 0, 1];
const FRESH_MS = 30 * 60_000;
const PARTIAL_MS = 2 * 60_000; // some titles still need their AniList id
const LOOKUPS = 50;

async function api(path: string) {
  const r = await fetch(API + path, {
    headers: { Authorization: "Bearer " + Deno.env.get("ANIMESCHEDULE_TOKEN") },
    signal: AbortSignal.timeout(15_000),
  });
  return { status: r.status, body: r.ok ? await r.json() : null };
}

function isoWeek(d: Date) {
  const t = new Date(Date.UTC(d.getUTCFullYear(), d.getUTCMonth(), d.getUTCDate()));
  t.setUTCDate(t.getUTCDate() + 4 - (t.getUTCDay() || 7));
  const year = t.getUTCFullYear();
  return { year, week: Math.ceil(((t.getTime() - Date.UTC(year, 0, 1)) / 86_400_000 + 1) / 7) };
}

async function build() {
  const rows: { route: string; air: number; ep: number; at: number; total: number }[] = [];
  const wanted = AIRS.flatMap((air, i) => WEEKS.map((w) => ({ air, i, ...isoWeek(new Date(Date.now() + w * 7 * 86_400_000)) })));
  await Promise.all(wanted.map(async ({ air, i, year, week }) => {
    const r = await api(`/timetables/${air}?year=${year}&week=${week}&tz=UTC`);
    if (!Array.isArray(r.body)) throw new Error("timetable " + r.status);
    for (const e of r.body) {
      const at = Math.floor(Date.parse(e.episodeDate) / 1000);
      if (!e.route || !(e.episodeNumber > 0) || !(at > 0)) continue;
      // A delayed episode has no dependable time: 0 means "not out, date unknown".
      const delayed = String(e.airingStatus).startsWith("delayed");
      rows.push({ route: e.route, air: i, ep: e.episodeNumber, at: delayed ? 0 : at, total: e.episodes ?? 0 });
    }
  }));

  // The timetable has no AniList id, so each title is looked up once and remembered.
  const routes = [...new Set(rows.map((r) => r.route))];
  const ids = new Map<string, number>();
  for (let i = 0; i < routes.length; i += 100) {
    const { data, error } = await cache().select("key,data").in("key", routes.slice(i, i + 100).map((r) => "route:" + r));
    if (error) throw new Error("cache read");
    for (const row of data) ids.set(row.key.slice(6), row.data.id);
  }
  const unknown = routes.filter((r) => !ids.has(r));
  const batch = unknown.slice(0, LOOKUPS);
  for (let i = 0; i < batch.length; i += 8) {
    await Promise.all(batch.slice(i, i + 8).map(async (route) => {
      const r = await api("/anime/" + encodeURIComponent(route)).catch(() => null);
      if (!r || (r.status !== 200 && r.status !== 404)) return; // try again next time
      const id = Number(/anime\/(\d+)/.exec(r.body?.websites?.aniList ?? "")?.[1] ?? 0);
      ids.set(route, id);
      await cache().upsert({ key: "route:" + route, data: { id } });
    }));
  }

  const shows = new Map<string, number[]>();
  for (const r of rows) {
    const id = ids.get(r.route);
    if (id) shows.set(`${id}:${r.air}:${r.ep}`, [id, r.air, r.ep, r.at, r.total]);
  }
  return { at: Math.floor(Date.now() / 1000), partial: unknown.length > batch.length, shows: [...shows.values()] };
}

// Every whole-title answer saved so far, so the app has them before a show is opened.
async function savedTitles() {
  const all: { key: string; data: { sub: number; dub: number } }[] = [];
  for (let from = 0; from < 5000; from += 1000) {
    const { data, error } = await cache().select("key,data").like("key", "anime:%").order("key").range(from, from + 999);
    if (error) throw new Error("cache read");
    all.push(...data);
    if (data.length < 1000) break;
  }
  return all;
}

// Looks up the most popular shows in Kiro's catalog ahead of time, a few per refresh.
async function prefill(known: Set<number>) {
  const { data } = await db.from("catalog").select("id").order("popularity", { ascending: false, nullsFirst: false }).limit(1000);
  const next = (data ?? []).map((r) => Number(r.id)).filter((id) => id > 0 && !known.has(id)).slice(0, 30);
  if (next.length) await titles(next);
}

async function refresh() {
  const board = await build();
  const saved = await savedTitles();
  const info = saved.filter((r) => r.data.sub === 1 || r.data.dub === 1)
    .map((r) => [Number(r.key.slice(6)), r.data.sub, r.data.dub]);
  const data = { ...board, info };
  await cache().upsert({ key: "board", data, fetched_at: new Date().toISOString() });
  if (!board.partial) {
    // @ts-ignore: provided by the Supabase edge runtime
    EdgeRuntime.waitUntil(prefill(new Set(saved.map((r) => Number(r.key.slice(6))))).catch((e) => console.error(String(e))));
  }
  return data;
}

// What AnimeSchedule says about whole titles, for shows the timetable doesn't cover.
const DAY_MS = 86_400_000;
const PER_MINUTE = 90; // stays under AnimeSchedule's 120 a minute

const aired = (date: unknown) => {
  const t = Date.parse(String(date));
  return t > 0 && t <= Date.now(); // AnimeSchedule writes year 1 for "no date"
};

function facts(a: any) {
  const started = a.status === "Finished" || a.status === "Ongoing";
  return {
    sub: started ? 1 : -1,
    // Only a finished show can be called dubbed all through; a missing date is "unknown", not "no".
    dub: a.status === "Finished" && aired(a.dubPremier) ? 1 : -1,
  };
}

const anilistId = (a: any) => Number(/anime\/(\d+)/.exec(a?.websites?.aniList ?? "")?.[1] ?? 0);

async function titles(ids: number[]) {
  const out = new Map<number, { sub: number; dub: number }>();
  const { data } = await cache().select("key,data,fetched_at").in("key", ids.map((id) => "anime:" + id));
  for (const row of data ?? []) {
    const ttl = row.data.sub === 1 && row.data.dub === 1 ? 30 * DAY_MS : DAY_MS;
    if (Date.now() - Date.parse(row.fetched_at) < ttl) out.set(Number(row.key.slice(6)), row.data);
  }
  let missing = ids.filter((id) => !out.has(id));
  const recent = await cache().select("key", { count: "exact", head: true })
    .like("key", "anime:%").gt("fetched_at", new Date(Date.now() - 60_000).toISOString());
  if (!missing.length || (recent.count ?? 0) >= PER_MINUTE) return out;

  const save = async (id: number, value: { sub: number; dub: number }) => {
    out.set(id, value);
    await cache().upsert({ key: "anime:" + id, data: value, fetched_at: new Date().toISOString() });
  };
  const batch = await api("/anime?" + missing.map((id) => "anilist-ids=" + id).join("&")).catch(() => null);
  for (const a of batch?.body?.anime ?? []) {
    const id = anilistId(a);
    if (missing.includes(id)) await save(id, facts(a));
  }
  missing = missing.filter((id) => !out.has(id));
  for (let i = 0; i < missing.length; i += 5) {
    await Promise.all(missing.slice(i, i + 5).map(async (id) => {
      const r = await api("/anime?anilist-ids=" + id).catch(() => null);
      if (!r || (r.status !== 200 && r.status !== 404)) return;
      const found = r.body?.anime ?? [];
      const a = found.find((x: any) => anilistId(x) === id) ?? (found.length === 1 ? found[0] : null);
      await save(id, a ? facts(a) : { sub: -1, dub: -1 });
    }));
  }
  return out;
}

const reply = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

Deno.serve(async (req: Request) => {
  if (req.method !== "GET") return reply(405, { error: "GET only" });
  const asked = new URL(req.url).searchParams.get("ids");
  if (asked !== null) {
    const ids = [...new Set(asked.split(",").map(Number).filter((n) => Number.isInteger(n) && n > 0 && n < 10_000_000))].slice(0, 30);
    if (!ids.length) return reply(400, { error: "No ids" });
    try {
      return reply(200, { info: [...await titles(ids)].map(([id, v]) => [id, v.sub, v.dub]) });
    } catch (e) {
      console.error(String(e));
      return reply(503, { error: "Release times are unavailable" });
    }
  }
  const { data: row } = await cache().select("data,fetched_at").eq("key", "board").maybeSingle();
  if (row) {
    const age = Date.now() - Date.parse(row.fetched_at);
    if (age > (row.data.partial ? PARTIAL_MS : FRESH_MS)) {
      // Claim the refresh first so only one request does it, and answer with the saved copy meanwhile.
      const claim = await cache().update({ fetched_at: new Date().toISOString() })
        .eq("key", "board").eq("fetched_at", row.fetched_at).select("key");
      if (claim.data?.length) {
        // @ts-ignore: provided by the Supabase edge runtime
        EdgeRuntime.waitUntil(refresh().catch((e) => console.error(String(e))));
      }
    }
    return reply(200, row.data);
  }
  try {
    return reply(200, await refresh());
  } catch (e) {
    console.error(String(e));
    return reply(503, { error: "Release times are unavailable" });
  }
});
