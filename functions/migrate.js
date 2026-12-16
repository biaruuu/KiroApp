// Owner-only, one-time move from private votes to paired atomic batches.
// Use the already authorized Firebase CLI account. No service key is written to disk.
const project = "kiro-4428a";
const mod = file => require("firebase-tools/lib/" + file);
const path = require("node:path");
const fs = require("node:fs");
const db = "projects/" + project + "/databases/(default)/documents";
const flag = db + "/kiroBackend/counters";
const str = stringValue => ({stringValue});
const num = n => ({integerValue:String(n)});
const options = {project, projectRoot:path.resolve(__dirname,".."), nonInteractive:true};
const mode = value => ({name:flag,fields:{mode:str(value)}});

async function migrate() {
  const auth = mod("auth");
  auth.setActiveAccount(options,auth.selectAccount("kirokaneki1@gmail.com",options.projectRoot));
  await mod("requireAuth").requireAuth(options);
  const client = host => new (mod("apiv2").Client)({urlPrefix:"https://"+host+".googleapis.com",apiVersion:"v1"});
  const endpoint = client("firestore");
  const opts = {skipLog:{reqBody:true,resBody:true}};
  const release = await client("firebaserules").get("/projects/"+project+"/releases/cloud.firestore");
  const live = (await mod("gcp/rules").getRulesetContent(release.body.rulesetName))[0].content;
  const expected = fs.readFileSync(path.join(options.projectRoot,"firestore.rules"),"utf8");
  if(live.trim().replace(/\r/g,"") !== expected.trim().replace(/\r/g,"")) throw Error("Review rule differences first");
  const rpc = async (name,body) => (await endpoint.post("/"+db+":"+name,body,opts)).body;
  const state = async () => (await rpc("batchGet",{documents:[flag,db+"/kiroBackend/status"]}));
  const flags=await state();
  const status=flags.find(x=>x.found?.name===flag)?.found;
  if(status?.fields.mode.stringValue==="atomic") return console.log("Already migrated");
  if(flags.some(x=>x.found?.fields?.totals?.booleanValue)) throw Error("Server counters already active");
  async function rows(group,field,limit) {
    const result=await rpc("runQuery",{structuredQuery:{
      from:[{collectionId:group,allDescendants:true}],select:{fields:[{fieldPath:field}]},limit
    }});
    return result.filter(x=>x.document).map(x=>x.document);
  }
  async function inventory() {
    const votes=await rows("episodeReactions","vote",2001);
    if(votes.length>2000) throw Error("Stop for paginated migration and quota review");
    const counts=new Map();
    for(const doc of votes) {
      const [branch,user,collection,key,...other]=doc.name.substring(db.length+1).split("/");
      if(branch!=="users" || collection!=="episodeReactions" || other.length) continue;
      const vote=doc.fields?.vote?.stringValue;
      if(!user || !/^[1-9]\d{0,9}_[1-9]\d{0,6}$/.test(key) || !["up","down"].includes(vote))
        throw Error("Unexpected existing vote. Review privately before enabling totals.");
      const count=counts.get(key)||{likes:0,dislikes:0};
      count[vote==="up"?"likes":"dislikes"]++;
      counts.set(key,count);
    }
    if(counts.size>450) throw Error("Stop for larger migration");
    console.log("Private votes:",votes.length,"episode totals:",counts.size);
    return counts;
  }
  if((await rows("episodeTotals","likes",1)).length) throw Error("Existing totals require review");
  await inventory();
  if(!process.argv.includes("--apply")) return console.log("Inventory only");
  if(status && status.fields.mode.stringValue!=="legacy") throw Error("Another migration may be in progress");
  const freeze=await rpc("commit",{writes:[{update:mode("migrating"),currentDocument:status?{updateTime:status.updateTime}:{exists:false}}]});
  const lock={updateTime:freeze.writeResults[0].updateTime};
  try {
    // Never publish partial counts. Re-read after closing legacy writes.
    const counts=await inventory();
    const writes=Array.from(counts,([key,t])=>({
      update:{name:db+"/episodeTotals/"+key,fields:{likes:num(t.likes),dislikes:num(t.dislikes)}},
      updateTransforms:[{fieldPath:"updatedAt",setToServerValue:"REQUEST_TIME"}],
      currentDocument:{exists:false}
    }));
    writes.push({update:mode("atomic"),currentDocument:lock});
    await rpc("commit",{writes});
  } catch(e) {
    await rpc("commit",{writes:[{update:mode("legacy"),currentDocument:lock}]});
    throw e;
  }
  const confirmed=await state();
  if(!confirmed.some(x=>x.found?.fields?.mode?.stringValue==="atomic")) throw Error("Verify backend flag");
  console.log("Atomic totals published. Client listener verification remains separate.");
}
migrate().catch(error=>{console.error(error.status||"",error.context?.body?.error?.status||error.message);process.exitCode=1});
