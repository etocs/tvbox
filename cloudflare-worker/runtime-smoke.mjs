import assert from "node:assert/strict";
import {Miniflare} from "miniflare";
import {readFileSync} from "node:fs";
const admin="https://tvbox-admin.example.com", device="https://tvbox-device.example.com", iss="https://test-team.cloudflareaccess.com", aud="a".repeat(64), token="b".repeat(64);
const algorithm={name:"RSASSA-PKCS1-v1_5",modulusLength:2048,publicExponent:new Uint8Array([1,0,1]),hash:"SHA-256"};
const pair=await crypto.subtle.generateKey(algorithm,true,["sign","verify"]);
const jwk=await crypto.subtle.exportKey("jwk",pair.publicKey); jwk.kid="fixture";
const b64=x=>Buffer.from(x).toString("base64url");
const data=b64(JSON.stringify({alg:"RS256",kid:"fixture"}))+"."+b64(JSON.stringify({iss,aud:[aud],sub:"qa",exp:Math.floor(Date.now()/1000)+120}));
const jwt=data+"."+b64(await crypto.subtle.sign(algorithm,pair.privateKey,new TextEncoder().encode(data)));
const fixtureScript=`export default {fetch(request){return new URL(request.url).pathname==="/cdn-cgi/access/certs"?Response.json({keys:[${JSON.stringify(jwk)}]}):new Response("fixture only",{status:404})}};`;
const mf=new Miniflare({workers:[
  {name:"tvbox",modules:true,script:readFileSync(new URL("./worker.mjs",import.meta.url),"utf8"),compatibilityDate:"2026-06-01",bindings:{ADMIN_ORIGIN:admin,DEVICE_ORIGIN:device,ACCESS_ISSUER:iss,ACCESS_AUD:aud,DEVICE_TOKEN:token},d1Databases:{DB:"tvbox-runtime-qa"},outboundService:"fixture"},
  {name:"fixture",modules:true,script:fixtureScript,compatibilityDate:"2026-06-01"}
]});
try {
  const worker={fetch:(...args)=>mf.dispatchFetch(...args)}, db=await mf.getD1Database("DB","tvbox");
  for(const stmt of readFileSync(new URL("./schema.sql",import.meta.url),"utf8").split(";").map(s=>s.trim()).filter(Boolean)) await db.prepare(stmt).run();
  const adminHeaders={"Cf-Access-Jwt-Assertion":jwt};
  const poll=()=>worker.fetch(device+"/v1/device/poll",{method:"POST",headers:{Authorization:"Bearer "+token,"Content-Type":"application/json"},body:JSON.stringify({version:"1.4.0",enabled:true,refreshing:false,sources:5})});
  assert.equal((await worker.fetch(admin+"/")).status,403);
  assert.equal((await worker.fetch(admin+"/",{headers:adminHeaders})).status,200);
  assert.equal((await poll()).status,200);
  const refresh=await worker.fetch(admin+"/v1/admin/refresh",{method:"POST",headers:{...adminHeaders,Origin:admin,"X-TVBox-Action":"refresh"}});
  if(refresh.status!==202)console.log(refresh.status,await refresh.clone().text()); assert.equal(refresh.status,202);
  const {command}=await poll().then(r=>r.json());
  assert.equal(command.action,"refresh_sources");
  assert.equal((await poll().then(r=>r.json())).command,null);
  const res=await worker.fetch(device+"/v1/device/ack",{method:"POST",headers:{Authorization:"Bearer "+token,"Content-Type":"application/json"},body:JSON.stringify({id:command.id,result:"accepted"})});
  assert.equal((await res.json()).acknowledged,true);
  const state=await worker.fetch(admin+"/v1/admin/status",{headers:adminHeaders}).then(r=>r.json());
  assert.equal(state.device.sources,5);
  assert.equal(state.command.state,"accepted");
  console.log("Miniflare / workerd / D1: access denied when unsigned; signed Access -> device heartbeat -> queue -> claim once -> ACK -> status all passed.");
} finally { await mf.dispose(); }
