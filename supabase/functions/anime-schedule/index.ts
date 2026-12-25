// Sub, dub and raw release times from AnimeSchedule.net (https://animeschedule.net), for the Kiro app.
// The application token stays here as the ANIMESCHEDULE_TOKEN secret. The function takes no
// parameters and serves one cached board, so callers cannot make it spend AnimeSchedule's limit.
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

async function refresh() {
  const data = await build();
  await cache().upsert({ key: "board", data, fetched_at: new Date().toISOString() });
  return data;
}

const reply = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

Deno.serve(async (req: Request) => {
  if (req.method !== "GET") return reply(405, { error: "GET only" });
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
