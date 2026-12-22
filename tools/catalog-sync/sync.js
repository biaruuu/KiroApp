// Kiro catalog sync. Runs from GitHub Actions every 15 minutes (see .github/workflows/catalog-sync.yml).
// Keeps the Supabase tables `catalog`, `catalog_sections` and `catalog_feed` fresh from AniList,
// and fills TMDB title artwork. Public anime facts only: never stream links, never user data.
// One polite caller: ~25 requests/min, honours 429 / Retry-After, stops early when rate limited. No proxies.
"use strict";

const ANILIST = "https://graphql.anilist.co";
const TMDB = "https://api.themoviedb.org/3";
const TMDB_KEY = (process.env.TMDB_API_KEY || "").trim();
const GAP_MS = 3000;                 // ~20 requests a minute
const RUN_BUDGET_MS = 9 * 60_000;    // the workflow times out at 12 minutes
const LOCK_MS = 12 * 60_000;
const BACKFILL_PAGES_PER_RUN = 2;    // after the first full walk: 2 x 50 titles a run
const FIRST_FILL_MS = 6 * 60_000;    // until then, fetch pages for up to 6 minutes of each run
const FIRST_YEAR = 1917;
const TMDB_PER_RUN = 400;         // stops earlier when the run's time is up
const TMDB_FRESH_MS = 30 * 86400_000;
const TMDB_MISS_MS = 7 * 86400_000;
const STARTED = Date.now();

const SUPABASE_URL = (process.env.SUPABASE_URL || "https://zfbkthxyvpqyckredjbo.supabase.co").replace(/\/$/, "");
const SECRET = (process.env.SUPABASE_SECRET_KEY || "").trim();

// Small REST helper. The secret key only travels in the apikey header and is never printed.
async function sb(path, { method = "GET", body, prefer } = {}) {
  const headers = { apikey: SECRET, "Content-Type": "application/json" };
  if (prefer) headers.Prefer = prefer;
  const res = await fetch(`${SUPABASE_URL}/rest/v1/${path}`, { method, headers, body: body ? JSON.stringify(body) : undefined });
  if (!res.ok) throw new Error(`Supabase ${res.status} on ${path.split("?")[0]}: ${(await res.text()).slice(0, 200)}`);
  return res;
}
const select = async (path) => (await sb(path)).json();
async function upsert(table, rows, key) {
  for (let i = 0; i < rows.length; i += 200) {
    await sb(`${table}?on_conflict=${key}`, { method: "POST", body: rows.slice(i, i + 200), prefer: "resolution=merge-duplicates,return=minimal" });
  }
  state.written += rows.length;
}

const state = { requests: 0, rateLimited: false, errors: [], written: 0, added: 0, read: 0 };
let lastCall = 0;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const overBudget = () => Date.now() - STARTED > RUN_BUDGET_MS;

class RateLimited extends Error {}

async function anilist(query, variables) {
  for (let attempt = 0; attempt < 5; attempt++) {
    const wait = lastCall + GAP_MS - Date.now();
    if (wait > 0) await sleep(wait);
    lastCall = Date.now();
    state.requests++;
    let res;
    try {
      res = await fetch(ANILIST, {
        method: "POST",
        headers: { "Content-Type": "application/json", Accept: "application/json" },
        body: JSON.stringify({ query, variables: variables || {} }),
      });
    } catch (e) {
      if (attempt === 2) throw e;
      await sleep(2000 * (attempt + 1));
      continue;
    }
    if (res.status === 429) {
      const retry = Math.min(60, Number(res.headers.get("retry-after")) || 30);
      // Wait as long as AniList says, if this run still has the time for it.
      if (attempt < 4 && Date.now() - STARTED + retry * 1000 < FIRST_FILL_MS) { await sleep((retry + 1) * 1000); continue; }
      state.rateLimited = true;
      throw new RateLimited(`AniList asked us to wait ${retry}s`);
    }
    if (res.status >= 500) { await sleep(3000 * (attempt + 1)); continue; }
    const body = await res.json().catch(() => null);
    if (!res.ok || !body || body.errors) {
      throw new Error(`AniList ${res.status}: ${(body && body.errors && body.errors[0] && body.errors[0].message) || "bad answer"}`);
    }
    return body.data;
  }
  throw new Error("AniList did not answer");
}

const MEDIA = `fragment M on Media { id idMal title { romaji english native } format status episodes season seasonYear genres
  averageScore popularity description coverImage { extraLarge large color } bannerImage
  studios(isMain: true) { nodes { name } } nextAiringEpisode { episode airingAt } isAdult }`;

// ---- shaping ---------------------------------------------------------------------------------------------
const clip = (s, n) => (typeof s === "string" ? s.slice(0, n) : null);
function toDoc(m) {
  const next = m.nextAiringEpisode;
  return {
    id: m.id,
    id_mal: m.idMal || 0,
    title_romaji: clip(m.title && m.title.romaji, 300) || "",
    title_english: clip(m.title && m.title.english, 300) || "",
    title_native: clip(m.title && m.title.native, 300) || "",
    format: m.format || "",
    status: m.status || "",
    episodes: m.episodes || 0,
    season: m.season || "",
    season_year: m.seasonYear || 0,
    genres: (m.genres || []).slice(0, 30),
    average_score: m.averageScore || 0,
    popularity: m.popularity || 0,
    description: clip(m.description, 2000) || "",
    cover_large: clip(m.coverImage && m.coverImage.large, 500) || "",
    cover_extra_large: clip(m.coverImage && m.coverImage.extraLarge, 500) || "",
    cover_color: clip(m.coverImage && m.coverImage.color, 20) || "",
    banner_image: clip(m.bannerImage, 500) || "",
    studios: ((m.studios && m.studios.nodes) || []).map((n) => clip(n.name, 100)).filter(Boolean).slice(0, 30),
    next_airing: next ? { episode: next.episode, airingAt: next.airingAt } : null,
    latest_episode: next ? Math.max(0, next.episode - 1) : (m.episodes || 0),
  };
}
// Small card used inside section documents (what the app needs to draw a card and open the details page).
function toCard(m) {
  const d = toDoc(m);
  return {
    id: d.id, tr: d.title_romaji, te: d.title_english, tn: d.title_native, cl: d.cover_large, cx: d.cover_extra_large,
    cc: d.cover_color, b: d.banner_image, s: d.average_score, e: d.episodes, f: d.format, y: d.season_year,
    g: d.genres.slice(0, 6), st: d.status, d: clip(m.description, 600) || "",
  };
}
// The database returns JSON object keys in its own order, so compare with sorted keys.
const stable = (v) => Array.isArray(v) ? v.map(stable)
  : v && typeof v === "object" ? Object.fromEntries(Object.keys(v).sort().map((k) => [k, stable(v[k])])) : v;
const same = (a, b) => JSON.stringify(stable(a)) === JSON.stringify(stable(b));
const OWN = Object.keys(toDoc({ id: 1, title: {} }));

async function upsertMany(mediaList) {
  const wanted = new Map();
  for (const m of mediaList) if (m && m.id && !m.isAdult) wanted.set(m.id, toDoc(m));
  if (!wanted.size) return;
  const ids = [...wanted.keys()];
  const have = new Map();
  for (let i = 0; i < ids.length; i += 100) {
    const rows = await select(`catalog?select=${OWN.join(",")}&id=in.(${ids.slice(i, i + 100).join(",")})`);
    for (const r of rows) have.set(r.id, r);
  }
  state.read += ids.length;
  const changed = [];
  const stamp = new Date().toISOString();
  for (const [id, fresh] of wanted) {
    const old = have.get(id);
    if (old && OWN.every((k) => same(old[k] ?? null, fresh[k] ?? null))) continue;
    if (!old) state.added++;
    changed.push({ ...fresh, fetched_at: stamp });
  }
  if (changed.length) await upsert("catalog", changed, "id");
}

// ---- steps -----------------------------------------------------------------------------------------------
async function stepAiring() {
  // Episodes that aired (or are about to) around now: refresh those titles right away.
  const now = Math.floor(Date.now() / 1000);
  const q = `query($a:Int,$b:Int){ Page(perPage:50){ airingSchedules(airingAt_greater:$a, airingAt_lesser:$b){ mediaId } } }`;
  const d = await anilist(q, { a: now - 45 * 60, b: now + 10 * 60 });
  const ids = [...new Set(d.Page.airingSchedules.map((x) => x.mediaId))];
  if (ids.length) await refreshIds(ids);
}
async function refreshIds(ids) {
  for (let i = 0; i < ids.length; i += 50) {
    const part = ids.slice(i, i + 50);
    const d = await anilist(`query($ids:[Int]){ Page(perPage:50){ media(type:ANIME,id_in:$ids){ ...M } } } ${MEDIA}`, { ids: part });
    await upsertMany(d.Page.media);
  }
}

function currentSeason(date = new Date()) {
  const m = date.getUTCMonth() + 1;
  const season = m <= 3 ? "WINTER" : m <= 6 ? "SPRING" : m <= 9 ? "SUMMER" : "FALL";
  return { season, year: date.getUTCFullYear() };
}

// key -> [media args, count]. Same rows the app's Home uses, so Home can paint straight from them.
function sectionDefs() {
  const { season, year } = currentSeason();
  return {
    trending: ["status_in: [RELEASING, FINISHED], sort: TRENDING_DESC", 10],
    season: [`season: ${season}, seasonYear: ${year}, sort: POPULARITY_DESC`, 16],
    popular: ["sort: POPULARITY_DESC", 16],
    romance: ['genre: "Romance", sort: TRENDING_DESC', 16],
    sports: ['genre: "Sports", sort: POPULARITY_DESC', 16],
    scifi: ['genre: "Sci-Fi", sort: POPULARITY_DESC', 16],
    fantasy: ['genre: "Fantasy", sort: POPULARITY_DESC', 16],
    topRated: ["sort: SCORE_DESC", 16],
    upcoming: ["status: NOT_YET_RELEASED, sort: POPULARITY_DESC", 16],
    fresh: ["status: RELEASING, sort: TRENDING_DESC", 16],
    binge: ["status: FINISHED, episodes_greater: 11, sort: SCORE_DESC", 16],
    action: ['genre: "Action", sort: TRENDING_DESC', 16],
    comedy: ['genre: "Comedy", sort: TRENDING_DESC', 16],
    adventure: ['genre: "Adventure", sort: POPULARITY_DESC', 16],
    drama: ['genre: "Drama", sort: POPULARITY_DESC', 16],
    mystery: ['genre: "Mystery", sort: POPULARITY_DESC', 16],
    slice: ['genre: "Slice of Life", sort: POPULARITY_DESC', 16],
    supernatural: ['genre: "Supernatural", sort: POPULARITY_DESC', 16],
    mecha: ['genre: "Mecha", sort: POPULARITY_DESC', 16],
    music: ['genre: "Music", sort: POPULARITY_DESC', 16],
    isekai: ['tag: "Isekai", sort: POPULARITY_DESC', 16],
    psych: ['genre: "Psychological", sort: POPULARITY_DESC', 16],
    horror: ['genre: "Horror", sort: POPULARITY_DESC', 16],
  };
}

async function stepSections() {
  const defs = sectionDefs();
  const keys = Object.keys(defs);
  for (let i = 0; i < keys.length; i += 8) {
    const part = keys.slice(i, i + 8);
    const rows = part.map((k) => `${k}: Page(page:1, perPage:${defs[k][1]}){ media(type: ANIME, ${defs[k][0]}, isAdult:false){ ...M } }`).join(" ");
    const d = await anilist(`query{ ${rows} } ${MEDIA}`);
    const old = new Map((await select(`catalog_sections?select=key,items&key=in.(${part.join(",")})`)).map((r) => [r.key, r.items]));
    const changed = [];
    for (const k of part) {
      const media = (d[k] && d[k].media) || [];
      if (!media.length) continue;
      const items = media.map(toCard);
      if (old.has(k) && same(old.get(k), items)) continue;
      changed.push({ key: k, items, updated_at: new Date().toISOString() });
    }
    if (changed.length) await upsert("catalog_sections", changed, "key");
  }
}

async function stepFeed() {
  // Newest titles added to AniList, newest first. New ones become catalog docs at once.
  const d = await anilist(`query{ Page(perPage:30){ media(type:ANIME, isAdult:false, sort:ID_DESC){ ...M } } } ${MEDIA}`);
  const media = d.Page.media;
  await upsertMany(media);
  const ids = media.filter((m) => !m.isAdult).map((m) => m.id);
  const old = await select("catalog_feed?select=ids&key=eq.latest");
  if (!old.length || !same(old[0].ids, ids)) await upsert("catalog_feed", [{ key: "latest", ids, updated_at: new Date().toISOString() }], "key");
}

// Every anime, one start year at a time (newest first), then the announced ones that have no date yet (year 0).
// The cursor is year * 1000 + page. AniList caps how far one query can page, so it is split by year.
async function stepBackfill(meta) {
  const newest = new Date().getUTCFullYear() + 2;
  let year = Math.floor(meta.cursor / 1000), page = meta.cursor % 1000;
  if (meta.cursor < 1000) { year = newest; page = meta.cursor >= 1 && meta.cursor < 1000 ? 1 : page; }
  if (meta.cursor < 0) { year = 0; page = -meta.cursor; }
  const first = !meta.passes;
  for (let i = 0; first ? Date.now() - STARTED < FIRST_FILL_MS : i < BACKFILL_PAGES_PER_RUN; i++) {
    const filter = year === 0
      ? "status: NOT_YET_RELEASED"
      : `startDate_greater: ${year * 10000 - 1}, startDate_lesser: ${(year + 1) * 10000}`;
    const d = await anilist(`query($p:Int){ Page(page:$p, perPage:50){ pageInfo{ hasNextPage } media(type:ANIME, isAdult:false, sort:ID, ${filter}){ ...M } } } ${MEDIA}`, { p: page });
    await upsertMany(d.Page.media);
    if (d.Page.pageInfo.hasNextPage) page++;
    else {
      page = 1;
      if (year === 0) { year = newest; meta.passes++; meta.cursor = year * 1000 + 1; break; }
      year = year > FIRST_YEAR ? year - 1 : 0;
    }
    meta.cursor = year === 0 ? -page : year * 1000 + page;
  }
}

// ---- TMDB title artwork ----------------------------------------------------------------------------------
const norm = (s) => String(s || "").toLowerCase().normalize("NFKD").replace(/[^a-z0-9]+/g, " ").trim();
async function tmdb(path, params) {
  const url = new URL(TMDB + path);
  url.searchParams.set("api_key", TMDB_KEY);
  for (const [k, v] of Object.entries(params || {})) url.searchParams.set(k, v);
  const res = await fetch(url);
  if (!res.ok) throw new Error(`TMDB ${res.status}`);
  return res.json();
}
function pickCert(results, field) {
  let inC = null, us = null, other = null;
  for (const r of results || []) {
    const v = String(r[field] || "").trim();
    if (!v || v === "NR") continue;
    if (r.iso_3166_1 === "IN" && !inC) inC = v; else if (r.iso_3166_1 === "US" && !us) us = v; else if (!other) other = v;
  }
  if (inC) return inC;
  const v = us || other; if (!v) return null;
  switch (v.toUpperCase()) {
    case "TV-MA": case "R": case "NC-17": case "18+": return "A 18+";
    case "TV-14": case "PG-13": return "U/A 13+";
    case "TV-PG": case "PG": return "U/A 7+";
    case "TV-G": case "TV-Y": case "TV-Y7": case "G": return "U";
    default: return v;
  }
}
async function tmdbFor(doc) {
  const movie = doc.format === "MOVIE";
  const names = [doc.titleEnglish, doc.titleRomaji].filter(Boolean);
  const wanted = new Set(names.map(norm));
  for (const type of movie ? ["movie", "tv"] : ["tv", "movie"]) {
    for (const name of names) {
      const r = await tmdb(`/search/${type}`, { query: name, include_adult: "false" });
      const hit = (r.results || []).slice(0, 8).find((x) => {
        const t = norm(type === "movie" ? x.title : x.name), o = norm(type === "movie" ? x.original_title : x.original_name);
        const year = Number(String(type === "movie" ? x.release_date : x.first_air_date).slice(0, 4)) || 0;
        const yearOk = !doc.seasonYear || !year || Math.abs(year - doc.seasonYear) <= 1;
        return yearOk && (wanted.has(t) || wanted.has(o));
      });
      if (!hit) continue;
      const d = await tmdb(`/${type}/${hit.id}`, {
        append_to_response: `images,${type === "movie" ? "release_dates" : "content_ratings"}`,
        include_image_language: "en,ja,zh,ko,null",
      });
      const logos = (d.images && d.images.logos) || [];
      const logo = (logos.find((l) => l.iso_639_1 === "en") || logos[0] || {}).file_path;
      const posters = (d.images && d.images.posters) || [];
      const textless = posters.filter((p) => !p.iso_639_1).sort((a, b) => b.vote_average - a.vote_average)[0];
      const en = posters.filter((p) => p.iso_639_1 === "en").sort((a, b) => b.vote_average - a.vote_average)[0];
      const art = (textless && textless.file_path) || d.poster_path;
      let cert = null;
      if (type === "tv") cert = pickCert(d.content_ratings && d.content_ratings.results, "rating");
      else {
        const flat = [];
        for (const r of (d.release_dates && d.release_dates.results) || []) {
          const x = (r.release_dates || []).find((y) => y.certification);
          if (x) flat.push({ iso_3166_1: r.iso_3166_1, certification: x.certification });
        }
        cert = pickCert(flat, "certification");
      }
      return {
        tmdbId: hit.id, tmdbType: type, tmdbBy: "server", tmdbHasLogo: !!logo,
        logoUrl: logo ? "https://image.tmdb.org/t/p/w500" + logo : "",
        rating: d.vote_average || 0, certification: cert || "",
        posterUrl: art ? "https://image.tmdb.org/t/p/original" + art : "",
        cardPosterUrl: en ? "https://image.tmdb.org/t/p/w500" + en.file_path : "",
        textlessCardUrl: textless ? "https://image.tmdb.org/t/p/w500" + textless.file_path : "",
      };
    }
  }
  return null; // no confident match: the app falls back to its own matcher
}
async function stepTmdb() {
  if (!TMDB_KEY) return;
  const now = Date.now();
  // Due = not checked for 30 days. A title with no confident match is stamped 23 days old, so it is due again in 7.
  const rows = await select(`catalog?select=id,format,title_english,title_romaji,season_year&tmdb_checked_at=lt.${now - TMDB_FRESH_MS}&order=tmdb_checked_at.asc,popularity.desc&limit=${TMDB_PER_RUN}`);
  state.read += rows.length;
  for (const row of rows) {
    if (overBudget()) break;
    let m = null;
    try {
      m = await tmdbFor({ format: row.format, titleEnglish: row.title_english, titleRomaji: row.title_romaji, seasonYear: row.season_year });
    } catch (e) { state.errors.push(String(e.message).slice(0, 120)); continue; }
    const data = m ? {
      tmdb_id: m.tmdbId, tmdb_type: m.tmdbType, tmdb_has_logo: m.tmdbHasLogo, logo_url: m.logoUrl, rating: m.rating,
      certification: m.certification, poster_url: m.posterUrl, card_poster_url: m.cardPosterUrl,
      textless_card_url: m.textlessCardUrl, tmdb_checked_at: now,
    } : { tmdb_has_logo: false, tmdb_checked_at: now - (TMDB_FRESH_MS - TMDB_MISS_MS) };
    await sb(`catalog?id=eq.${row.id}`, { method: "PATCH", body: data, prefer: "return=minimal" });
    state.written++;
    await sleep(150);
  }
}

// ---- run -------------------------------------------------------------------------------------------------
const saveMeta = (data) => upsert("catalog_meta", [{ key: "sync", ...data }], "key");

async function main() {
  if (!SECRET) throw new Error("SUPABASE_SECRET_KEY is not set");
  const row = (await select("catalog_meta?key=eq.sync"))[0] || {};
  const meta = { cursor: row.cursor_page || 1, passes: row.passes || 0 };
  if (row.lock_until && row.lock_until > Date.now()) { console.log("Another run is still going. Skipping."); return; }
  await saveMeta({ lock_until: Date.now() + LOCK_MS });

  const slot = Math.floor(Date.now() / (15 * 60_000));
  const steps = [["airing", stepAiring], ["feed", stepFeed]];
  if (slot % 2 === 0 || !row.last_run) steps.push(["sections", stepSections]);
  steps.push(["backfill", () => stepBackfill(meta)]);
  steps.push(["tmdb", stepTmdb]);
  for (const [name, fn] of steps) {
    if (overBudget()) { state.errors.push("ran out of time before " + name); break; }
    if (state.rateLimited && name !== "tmdb") continue; // AniList steps wait for the next run; TMDB still works
    try { await fn(); } catch (e) {
      state.errors.push(`${name}: ${String(e.message).slice(0, 160)}`);
    }
  }
  let total = row.doc_count || 0;
  try {
    const res = await sb("catalog?select=id&limit=1", { prefer: "count=exact" });
    total = Number((res.headers.get("content-range") || "").split("/")[1]) || total;
  } catch (_) { /* keep the old number */ }
  await saveMeta({
    cursor_page: meta.cursor, passes: meta.passes, last_run: new Date().toISOString(), last_added: state.added, last_written: state.written,
    last_requests: state.requests, last_error: state.errors.join(" | ").slice(0, 500), rate_limited: state.rateLimited,
    doc_count: total, lock_until: 0,
  });
  console.log(JSON.stringify({ requests: state.requests, read: state.read, written: state.written, added: state.added, errors: state.errors }));
}

main().catch(async (e) => {
  const message = String((e && e.message) || e).slice(0, 300);
  console.error("Catalog sync failed:", message);
  try { await saveMeta({ lock_until: 0, last_error: message, last_run: new Date().toISOString() }); } catch (_) { /* ignore */ }
  process.exit(1);
});
