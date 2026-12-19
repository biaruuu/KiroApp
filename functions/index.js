const {onDocumentCreated} = require("firebase-functions/v2/firestore");
const {onCall,HttpsError} = require("firebase-functions/v2/https");
const {getAuth} = require("firebase-admin/auth");
const {randomBytes, timingSafeEqual, scrypt} = require("node:crypto");
const derive = require("node:util").promisify(scrypt);
const {db,reconcile} = require("./reactions");

// Counts are validated by Firestore rules in the same write as the individual vote.
function identity(req, recent = false) {
  if (!req.auth?.token.email_verified) throw new HttpsError("unauthenticated","Verify your account.");
  if (recent && !(req.auth.token.auth_time > Date.now()/1000 - 240))
    throw new HttpsError("failed-precondition","Sign in again.");
  return req.auth.uid;
}

const hash = (pin,salt) => derive(pin,salt,32,{N:131072,r:8,p:1,maxmem:192*1024*1024});
exports.kiroProfile = onCall({memory:"512MiB",concurrency:1},async req => {
  const {id,action,pin,replacement,rating} = req.data || {};
  const valid = value => typeof value === "string" && /^\d{4}$/.test(value);
  if (typeof id !== "string" || !/^[\w-]{1,64}$/.test(id) ||
      !["verify","set","disable","reset","rating"].includes(action) ||
      (action === "rating" && ![0,7,12,14,16,18].includes(rating)) ||
      (action === "set" && !valid(replacement))) throw new HttpsError("invalid-argument","Invalid request.");
  const uid = identity(req, action === "reset");
  const ref = db.doc("kiroLocks/"+uid+"/profiles/"+id);
  const guard = db.doc("users/"+uid+"/guards/"+id);
  const result = await db.runTransaction(async tx => {
    const [old,tomb,publicState] = await tx.getAll(ref,db.doc("kiroDeletions/"+uid),guard);
    if (tomb.exists) throw new HttpsError("permission-denied","Account deletion pending.");
    if (!old.exists && action !== "reset") {
      if (publicState.get("locked")) throw new HttpsError("failed-precondition","Recover your PIN.");
      if (action !== "verify") identity(req,true);
    }
    if (old.exists && action !== "reset") {
      const {salt,digest,after,attempts} = old.data();
      if (Date.now() < after) return "Wait before retrying.";
      if (!valid(pin) || !timingSafeEqual(await hash(pin,salt),Buffer.from(digest,"hex"))) {
        const failures = (attempts || 0) + 1;
        tx.update(ref,{attempts:failures,after:Date.now()+Math.min(3600000,1000*2**Math.min(12,failures))});
        return "PIN did not match. Wait before retrying.";
      }
      tx.update(ref,{attempts:0,after:0});
    }
    if (action === "set") {
      const salt = randomBytes(24).toString("hex");
      tx.set(ref,{salt,digest:(await hash(replacement,salt)).toString("hex"),after:0,attempts:0});
    }
    if (["disable","reset"].includes(action)) tx.delete(ref);
    if (action === "rating") tx.set(guard,{rating},{merge:true});
    else if (action !== "verify") tx.set(guard,{locked:action==="set",revision:randomBytes(16).toString("hex")},{merge:true});
    return null;
  });
  if (result) throw new HttpsError("permission-denied",result);
  return {ok:true};
});

// Record explicit intent before doing any irreversible work. The worker is retryable.
exports.kiroDelete = onCall(async req => {
  const uid = identity(req,true);
  if (req.data?.confirm !== true) throw new HttpsError("invalid-argument","Confirm deletion.");
  const job = db.doc("kiroDeletions/"+uid);
  await db.runTransaction(async tx => {
    if (!(await tx.get(job)).exists) {
      const choices = ["I have another Kiro account","The shows I watch have ended","I found another service",
        "I’m no longer interested in anime","There’s a lack of dubbed content","I experience outages","Technical issues","Other"];
      const index = choices.indexOf(req.data.reason);
      if (index >= 0) tx.set(db.doc("kiroFeedback/deletionReasons"), {
        ["choice"+index]:require("firebase-admin/firestore").FieldValue.increment(1)
      },{merge:true});
      tx.create(job,{requested:Date.now()});
    }
  });
  return {accepted:true};
});

exports.kiroCleanup = onDocumentCreated({
  document:"kiroDeletions/{uid}",retry:true,timeoutSeconds:540
},async event => {
  const uid = event.params.uid;
  const job = db.doc("kiroDeletions/"+uid);
  if ((await job.get()).get("done")) return;
  const account = db.doc("users/"+uid);
  const ledger = db.doc("kiroLedger/"+uid);
  for (const entries of [account.collection("episodeReactions"),ledger.collection("entries")]) {
    for await (const entry of entries.stream()) await reconcile(uid,entry.id,true);
  }
  for (const name of ["feedback","reports","community"]) {
    for await (const row of db.collection(name).where("uid","==",uid).stream()) await row.ref.delete();
  }
  for await (const party of db.collection("parties").stream()) {
    if (party.get("hostUid") === uid) await db.recursiveDelete(party.ref);
    else {
      for (const group of ["members","requests"]) await party.ref.collection(group).doc(uid).delete();
      for (const [group,field] of [["messages","uid"],["signals","to"],["signals","from"]]) {
        for await (const row of party.ref.collection(group).where(field,"==",uid).stream()) await row.ref.delete();
      }
    }
  }
  for (const ref of [account,ledger,db.doc("kiroLocks/"+uid)]) await db.recursiveDelete(ref);
  for (const name of ["presence","leaderboard"]) await db.doc(name+"/"+uid).delete();
  try { await getAuth().deleteUser(uid); }
  catch (e) { if (e.code !== "auth/user-not-found") throw e; }
  // Retain a minimal write barrier against still-valid ID tokens.
  await job.set({done:true});
});

// Developer only: remove or block somebody's account. Removing reuses the same retryable cleanup as
// "delete my account" (kiroDeletions tombstone -> kiroCleanup). Nothing here trusts the client but the signed token.
const ADMIN_EMAIL = "yurischevalier@gmail.com";
exports.kiroAdminRemove = onCall(async req => {
  const email = req.auth?.token.email;
  if (!req.auth || req.auth.token.email_verified !== true || email !== ADMIN_EMAIL)
    throw new HttpsError("permission-denied","Only the developer can do this.");
  const target = req.data?.uid;
  if (typeof target !== "string" || !/^[\w-]{6,128}$/.test(target))
    throw new HttpsError("invalid-argument","Invalid account.");
  if (target === req.auth.uid) throw new HttpsError("failed-precondition","You cannot remove your own account here.");
  try {
    const user = await getAuth().getUser(target);
    if (user.email === ADMIN_EMAIL) throw new HttpsError("failed-precondition","That is the developer account.");
  } catch (e) {
    if (e instanceof HttpsError) throw e;
    if (e.code !== "auth/user-not-found") throw new HttpsError("internal","Could not look up the account.");
  }
  const {FieldValue,Timestamp} = require("firebase-admin/firestore");
  const hourAgo = Timestamp.fromMillis(Date.now() - 3600000);
  // One range filter only, so no composite index is needed.
  const recent = (await db.collection("adminAudit").where("at",">",hourAgo).get()).docs.filter(d => d.get("action") === "remove");
  if (recent.length >= 10) throw new HttpsError("resource-exhausted","Limit reached: 10 removals per hour.");
  // The person sees a clear message, then the cleanup deletes their data and sign-in.
  await db.doc("blocked/"+target).set({kind:"removed",at:FieldValue.serverTimestamp()});
  await db.doc("presence/"+target).delete().catch(() => {});
  await db.doc("kiroDeletions/"+target).create({requested:Date.now(),byAdmin:true}).catch(e => {
    if (e.code !== 6 && !/ALREADY_EXISTS/.test(String(e.message))) throw e;
  });
  await db.collection("adminAudit").add({action:"remove",targetUid:target,at:FieldValue.serverTimestamp()});
  return {ok:true};
});
