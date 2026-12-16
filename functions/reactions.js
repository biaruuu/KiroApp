const {initializeApp} = require("firebase-admin/app");
const {getFirestore, FieldValue} = require("firebase-admin/firestore");
initializeApp();
const db = getFirestore();

// Always reconcile current state, even for retried, reordered and pre-migration events.
async function reconcile(uid, key, deleting = false) {
  if (!/^[1-9]\d{0,9}_[1-9]\d{0,6}$/.test(key)) return;
  const vote = db.doc("users/"+uid+"/episodeReactions/"+key);
  const applied = db.doc("kiroLedger/"+uid+"/entries/"+key);
  const total = db.doc("episodeTotals/"+key);
  await db.runTransaction(async tx => {
    const [source, ledger, counts, tomb, mode] = await tx.getAll(vote, applied, total, db.doc("kiroDeletions/"+uid), db.doc("kiroBackend/counters"));
    if (mode.get("mode") === "atomic") {
      // The client already updated both documents. Only account cleanup needs a server adjustment.
      if (!deleting) return;
      const field = {up:"likes",down:"dislikes"}[source.get("vote")];
      if(field) {
        const current = counts.get(field);
        if(!Number.isSafeInteger(current) || current<1) throw Error("Invalid count during cleanup");
        tx.update(total,{[field]:current-1,updatedAt:FieldValue.serverTimestamp()});
      }
      tx.delete(vote);
      tx.delete(applied);
      return;
    }
    const desired = deleting || tomb.exists ? null : source.get("vote");
    const next = ["up","down"].includes(desired) ? desired : null;
    const last = ledger.get("vote") || null;
    if (deleting) tx.delete(vote);
    if (next === last) return;
    const delta = kind => Number(next === kind) - Number(last === kind);
    const likes = (counts.get("likes") || 0) + delta("up");
    const dislikes = (counts.get("dislikes") || 0) + delta("down");
    if (![likes,dislikes].every(n => Number.isSafeInteger(n) && n >= 0)) throw Error("Invalid counter state");
    tx.set(total, {likes, dislikes, updatedAt: FieldValue.serverTimestamp()});
    if (next) tx.set(applied, {vote:next});
    else tx.delete(applied);
  });
}
module.exports = {db,reconcile};
