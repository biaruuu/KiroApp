// Kiro catalog sync. Runs from GitHub Actions every 15 minutes (see .github/workflows/catalog-sync.yml).
// Keeps Firestore `catalog/{anilistId}`, `catalogSections/{key}` and `catalogFeed/latest` fresh from AniList,
// and fills TMDB title artwork. Public anime facts only: never stream links, never user data.
// One polite caller: ~25 requests/min, honours 429 / Retry-After, stops early when rate limited. No proxies.
"use strict";
const admin = require("firebase-admin");

const ANILIST = "https://graphql.anilist.co";
const TMDB = "https://api.themoviedb.org/3";
const TMDB_KEY = (process.env.TMDB_API_KEY || "").trim();
const GAP_MS = 2400;                 // ~25 requests a minute
const RUN_BUDGET_MS = 9 * 60_000;    // the workflow times out at 12 minutes
const LOCK_MS = 12 * 60_000;
const BACKFILL_PAGES_PER_RUN = 2;    // 2 x 50 titles
const BACKFILL_LAST_PAGE = 120;      // top ~6000 by popularity cycle through
const TMDB_PER_RUN = 20;
const TMDB_FRESH_MS = 30 * 86400_000;
const TMDB_MISS_MS = 7 * 86400_000;
const STARTED = Date.now();

admin.initializeApp();
const db = admin.firestore();
const FieldValue = admin.firestore.FieldValue;
const Timestamp = admin.firestore.Timestamp;

const state = { requests: 0, rateLimited: false, errors: [], written: 0, added: 0, read: 0 };
let lastCall = 0;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const overBudget = () => Date.now() - STARTED > RUN_BUDGET_MS;

class RateLimited extends Error {}

async function anilist(query, variables) {
  for (let attempt = 0; attempt < 3; attempt++) {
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
      if (attempt === 0 && retry <= 20) { await sleep(retry * 1000); continue; }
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
  const doc = {
    id: m.id,
    idMal: m.idMal || 0,
    titleRomaji: clip(m.title && m.title.romaji, 300) || "",
    titleEnglish: clip(m.title && m.title.english, 300) || "",
    titleNative: clip(m.title && m.title.native, 300) || "",
    format: m.format || "",
    status: m.status || "",
    episodes: m.episodes || 0,
    season: m.season || "",
    seasonYear: m.seasonYear || 0,
    genres: (m.genres || []).slice(0, 30),
    averageScore: m.averageScore || 0,
    popularity: m.popularity || 0,
    description: clip(m.description, 2000) || "",
    coverLarge: clip(m.coverImage && m.coverImage.large, 500) || "",
    coverExtraLarge: clip(m.coverImage && m.coverImage.extraLarge, 500) || "",
    coverColor: clip(m.coverImage && m.coverImage.color, 20) || "",
    bannerImage: clip(m.bannerImage, 500) || "",
    studios: ((m.studios && m.studios.nodes) || []).map((n) => clip(n.name, 100)).filter(Boolean).slice(0, 30),
    nextAiring: next ? { episode: next.episode, airingAt: next.airingAt } : null,
    latestEpisode: next ? Math.max(0, next.episode - 1) : (m.episodes || 0),
    schema: 1,
  };
  return doc;
}
// Small card used inside section documents (what the app needs to draw a card and open the details page).
function toCard(m) {
  const d = toDoc(m);
  return {
    id: d.id, tr: d.titleRomaji, te: d.titleEnglish, tn: d.titleNative, cl: d.coverLarge, cx: d.coverExtraLarge,
    cc: d.coverColor, b: d.bannerImage, s: d.averageScore, e: d.episodes, f: d.format, y: d.seasonYear,
    g: d.genres.slice(0, 6), st: d.status, d: clip(m.description, 600) || "",
  };
}
const same = (a, b) => JSON.stringify(a) === JSON.stringify(b);
const OWN = Object.keys(toDoc({ id: 1, title: {} }));

async function upsertMany(mediaList) {
  const wanted = new Map();
  for (const m of mediaList) if (m && m.id && !m.isAdult) wanted.set(m.id, toDoc(m));
  if (!wanted.size) return;
  const refs = [...wanted.keys()].map((id) => db.doc(`catalog/${id}`));
  const snaps = [];
  for (let i = 0; i < refs.length; i += 100) snaps.push(...(await db.getAll(...refs.slice(i, i + 100))));
  state.read += refs.length;
  let batch = db.batch(); let n = 0;
  for (const snap of snaps) {
    const id = Number(snap.id);
    const fresh = wanted.get(id);
    const old = snap.exists ? snap.data() : null;
    let changed = !old;
    if (old) for (const k of OWN) if (!same(old[k] === undefined ? null : old[k], fresh[k] === undefined ? null : fresh[k])) { changed = true; break; }
    if (!changed) continue;
    const data = { ...fresh, fetchedAt: FieldValue.serverTimestamp() };
    if (!old) { data.added = FieldValue.serverTimestamp(); data.tmdbCheckedAt = 0; state.added++; }
    batch.set(snap.ref, data, { merge: true });
    state.written++;
    if (++n >= 400) { await batch.commit(); batch = db.batch(); n = 0; }
  }
  if (n) await batch.commit();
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
    const refs = part.map((k) => db.doc(`catalogSections/${k}`));
    const snaps = await db.getAll(...refs); state.read += refs.length;
    const batch = db.batch(); let n = 0;
    part.forEach((k, idx) => {
      const media = (d[k] && d[k].media) || [];
      if (!media.length) return;
      const items = media.map(toCard);
      const old = snaps[idx].exists ? snaps[idx].data().items : null;
      if (old && same(old, items)) return;
      batch.set(refs[idx], { items, updatedAt: FieldValue.serverTimestamp(), schema: 1 });
      n++; state.written++;
    });
    if (n) await batch.commit();
  }
}

async function stepFeed() {
  // Newest titles added to AniList, newest first. New ones become catalog docs at once.
  const d = await anilist(`query{ Page(perPage:30){ media(type:ANIME, isAdult:false, sort:ID_DESC){ ...M } } } ${MEDIA}`);
  const media = d.Page.media;
  await upsertMany(media);
  const ids = media.filter((m) => !m.isAdult).map((m) => m.id);
  const ref = db.doc("catalogFeed/latest");
  const snap = await ref.get(); state.read++;
  if (!snap.exists || !same(snap.data().ids, ids)) {
    await ref.set({ ids, updatedAt: FieldValue.serverTimestamp() }); state.written++;
  }
}

async function stepBackfill(meta) {
  // Walk the most popular titles page by page, again and again, so the whole catalog keeps cycling.
  let page = Math.max(1, Math.min(BACKFILL_LAST_PAGE, Number(meta.cursor) || 1));
  for (let i = 0; i < BACKFILL_PAGES_PER_RUN && !overBudget(); i++) {
    const d = await anilist(`query($p:Int){ Page(page:$p, perPage:50){ pageInfo{ hasNextPage } media(type:ANIME, isAdult:false, sort:POPULARITY_DESC){ ...M } } } ${MEDIA}`, { p: page });
    await upsertMany(d.Page.media);
    page = d.Page.pageInfo.hasNextPage && page < BACKFILL_LAST_PAGE ? page + 1 : 1;
    meta.cursor = page;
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
  const snap = await db.collection("catalog").where("tmdbCheckedAt", "<", now - TMDB_FRESH_MS)
    .orderBy("tmdbCheckedAt").limit(TMDB_PER_RUN).get();
  state.read += snap.size;
  for (const s of snap.docs) {
    if (overBudget()) break;
    const doc = s.data();
    // Artwork the app's own (more careful) matcher saved is kept; only its due date moves.
    if (doc.tmdbBy === "app") { await s.ref.set({ tmdbCheckedAt: now }, { merge: true }); state.written++; continue; }
    let meta = null;
    try { meta = await tmdbFor(doc); } catch (e) { state.errors.push(String(e.message).slice(0, 120)); continue; }
    const data = meta
      ? { ...meta, tmdbCheckedAt: now }
      : { tmdbHasLogo: false, tmdbBy: "server", tmdbCheckedAt: now - (TMDB_FRESH_MS - TMDB_MISS_MS) };
    await s.ref.set(data, { merge: true }); state.written++;
    await sleep(300);
  }
}

// ---- run -------------------------------------------------------------------------------------------------
async function main() {
  const metaRef = db.doc("catalogMeta/sync");
  const snap = await metaRef.get();
  const meta = snap.exists ? snap.data() : {};
  if (meta.lockUntil && meta.lockUntil > Date.now()) { console.log("Another run is still going. Skipping."); return; }
  await metaRef.set({ lockUntil: Date.now() + LOCK_MS }, { merge: true });

  const slot = Math.floor(Date.now() / (15 * 60_000));
  const steps = [["airing", stepAiring], ["feed", stepFeed]];
  if (slot % 2 === 0) steps.push(["sections", stepSections]);
  steps.push(["backfill", () => stepBackfill(meta)]);
  steps.push(["tmdb", stepTmdb]);
  for (const [name, fn] of steps) {
    if (overBudget()) { state.errors.push("ran out of time before " + name); break; }
    try { await fn(); } catch (e) {
      state.errors.push(`${name}: ${String(e.message).slice(0, 160)}`);
      if (e instanceof RateLimited) break;
    }
  }
  let total = meta.docCount || 0;
  try { total = (await db.collection("catalog").count().get()).data().count; } catch (_) { /* keep the old number */ }
  await metaRef.set({
    cursor: meta.cursor || 1,
    lastRun: FieldValue.serverTimestamp(),
    lastAdded: state.added, lastWritten: state.written, lastRequests: state.requests,
    lastError: state.errors.length ? state.errors.join(" | ").slice(0, 500) : "",
    rateLimited: state.rateLimited, docCount: total, lockUntil: 0,
  }, { merge: true });
  console.log(JSON.stringify({ requests: state.requests, read: state.read, written: state.written, added: state.added, errors: state.errors }));
}

main().catch(async (e) => {
  console.error("Catalog sync failed:", String(e && e.message || e).slice(0, 300));
  try { await db.doc("catalogMeta/sync").set({ lockUntil: 0, lastError: String(e.message || e).slice(0, 300), lastRun: FieldValue.serverTimestamp() }, { merge: true }); } catch (_) { /* ignore */ }
  process.exit(1);
});
