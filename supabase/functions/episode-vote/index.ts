// One vote per Kiro account per episode. The caller proves who they are with a Firebase ID token;
// only a hash of the account id is stored. Deployed with verify_jwt off because the token is
// Firebase's, not Supabase's: it is verified here instead.
import { createRemoteJWKSet, jwtVerify } from "npm:jose@5.9.6";
import { createClient } from "npm:@supabase/supabase-js@2.45.4";

const PROJECT = "kiro-4428a";
const keys = createRemoteJWKSet(
  new URL("https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com"),
);
const db = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, {
  auth: { persistSession: false },
});

const reply = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

async function voterOf(req: Request): Promise<string | null> {
  const token = req.headers.get("Authorization")?.replace(/^Bearer /, "");
  if (!token) return null;
  try {
    const { payload } = await jwtVerify(token, keys, {
      issuer: `https://securetoken.google.com/${PROJECT}`,
      audience: PROJECT,
      algorithms: ["RS256"],
    });
    if (!payload.sub) return null;
    const hash = await crypto.subtle.digest("SHA-256", new TextEncoder().encode("kiro-vote:" + payload.sub));
    return Array.from(new Uint8Array(hash), (b) => b.toString(16).padStart(2, "0")).join("");
  } catch {
    return null;
  }
}

const whole = (n: unknown, max: number) => Number.isInteger(n) && (n as number) > 0 && (n as number) <= max;

Deno.serve(async (req: Request) => {
  if (req.method !== "POST") return reply(405, { error: "POST only" });
  const voter = await voterOf(req);
  if (!voter) return reply(401, { error: "Sign in again" });
  const body = await req.json().catch(() => null);

  // Account deletion: remove every vote this account cast.
  if (body?.action === "forget") {
    const { error } = await db.from("episode_votes").delete().eq("voter", voter);
    return error ? reply(500, { error: "Could not remove" }) : reply(200, { ok: true });
  }

  const { animeId, episode, vote } = body ?? {};
  if (!whole(animeId, 2147483647) || !whole(episode, 9999999) || ![-1, 0, 1].includes(vote)) {
    return reply(400, { error: "Bad request" });
  }
  const row = { anime_id: animeId, episode, voter };
  const saved = vote === 0
    ? await db.from("episode_votes").delete().match(row)
    : await db.from("episode_votes").upsert({ ...row, vote, updated_at: new Date().toISOString() });
  if (saved.error) return reply(500, { error: "Could not save" });

  const totals = await db.rpc("episode_totals", { p_anime: animeId, p_episode: episode }).single();
  if (totals.error) return reply(500, { error: "Could not count" });
  return reply(200, totals.data);
});
