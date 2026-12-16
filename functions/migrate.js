// Run with application default credentials after deploying the trigger. Safe to resume.
const {db, reconcile} = require("./reactions");
async function migrate() {
  if (!process.env.GOOGLE_CLOUD_PROJECT || process.argv[2] !== process.env.GOOGLE_CLOUD_PROJECT)
    throw Error("Supply the same verified project ID twice");
  let count = 0;
  for (const [group,parent] of [["episodeReactions","users"],["entries","kiroLedger"]]) {
    for await (const snap of db.collectionGroup(group).stream()) {
      const [root,uid,branch,key,...extra] = snap.ref.path.split("/");
      if (root !== parent || branch !== group || extra.length) continue;
      await reconcile(uid,key);
      count++;
    }
  }
  await db.doc("kiroBackend/status").set({totals:true,account:true});
  console.log("Reconciled",count,"documents");
}
migrate().catch(error => { console.error(error.message); process.exitCode = 1; });
