import test from "node:test";
import assert from "node:assert/strict";
import {DatabaseSync} from "node:sqlite";
import {readFileSync} from "node:fs";
import {handle,validAccess} from "./worker.mjs";

const ADMIN="https://tvbox-admin.example.com", DEVICE="https://tvbox-device.example.com";
const TOKEN="a".repeat(64), now=1800000000000;
function fixture() {
  const sqlite=new DatabaseSync(":memory:");
  sqlite.exec(readFileSync(new URL("./schema.sql",import.meta.url),"utf8"));
  const DB={prepare(q){return {bind(...args){return {
    async first(){const row=sqlite.prepare(q).get(...args);return row ? {...row}:null;},
    async run(){return {meta:{changes:Number(sqlite.prepare(q).run(...args).changes)}};}
  };}};}};
  const env={DB,ADMIN_ORIGIN:ADMIN,DEVICE_ORIGIN:DEVICE,DEVICE_TOKEN:TOKEN};
  const ping={version:"1.4.0",enabled:true,refreshing:false,sources:4};
  const auth={"Cf-Access-Jwt-Assertion":"test-only"};
  const command={...auth,Origin:ADMIN,"X-TVBox-Action":"refresh"};
  const pollHeaders={Authorization:"Bearer "+TOKEN,"Content-Type":"application/json"};
  const send=(url, args={}, t=now)=>handle(new Request(url,args),env,{now:t,verifyAccess:async val=>val==="test-only"});
  return {send,ping,auth,command,pollHeaders,sqlite};
}

test("end-to-end: auth, heartbeat, queue, claim once, acknowledge, expiry",async()=>{
  const {send,ping,auth,command,pollHeaders}=fixture();
  const poll=(b=ping,t=now)=>send(DEVICE+"/v1/device/poll",{method:"POST",headers:pollHeaders,body:JSON.stringify(b)},t);
  const get=(t=now)=>send(ADMIN+"/v1/admin/status",{headers:auth},t);
  const refresh=(t=now)=>send(ADMIN+"/v1/admin/refresh",{method:"POST",headers:command},t);
  assert.equal((await send(ADMIN+"/v1/admin/status")).status,403);
  assert.equal((await send(ADMIN+"/",{headers:auth})).status,200);
  assert.equal((await send(DEVICE+"/v1/device/poll",{method:"POST"})).status,401);
  assert.equal((await refresh()).status,409);
  assert.equal((await poll({...ping,enabled:false})).status,200);
  assert.equal((await refresh()).status,409);
  assert.equal((await poll()).status,200);
  assert.equal((await get().then(r=>r.json())).device.sources,4);
  assert.equal((await send(ADMIN+"/v1/admin/refresh",{method:"POST",headers:{...command,Origin:"https://other.example.com"}})).status,403);
  assert.equal((await refresh()).status,202);
  assert.equal((await refresh()).status,429);
  const action=(await poll().then(r=>r.json())).command;
  assert.equal(action.action,"refresh_sources");
  assert.equal((await poll().then(r=>r.json())).command,null);
  const ack=await send(DEVICE+"/v1/device/ack",{method:"POST",headers:pollHeaders,body:JSON.stringify({id:action.id,result:"accepted"})});
  assert.equal((await ack.json()).acknowledged,true);
  assert.equal((await get().then(r=>r.json())).command.state,"accepted");
  assert.equal((await get(now+36_000).then(r=>r.json())).online,false);
  await poll(ping,now+40_000);
  assert.equal((await refresh(now+40_000)).status,202);
  assert.equal((await get(now+161_000).then(r=>r.json())).command.state,"expired");
  assert.equal((await poll(ping,now+161_000).then(r=>r.json())).command,null);
});

test("route isolation, no files or command injection, and payload bound",async()=>{
  const {send,auth,pollHeaders}=fixture();
  for(const p of ["/file/","/action","/proxy","/v1/device/poll"]) assert.equal((await send(ADMIN+p,{headers:auth})).status,404);
  assert.equal((await send(DEVICE+"/v1/admin/status",{headers:pollHeaders})).status,404);
  assert.equal((await send("https://wrong.example.com/",{headers:auth})).status,404);
  assert.equal((await send(DEVICE+"/v1/device/poll",{method:"POST",headers:pollHeaders,body:"x".repeat(3000)})).status,400);
});

test("Access JWT verifies the RS256 signature, exact issuer and audience, expiry",async()=>{
  const issuer="https://test-team.cloudflareaccess.com", aud="0".repeat(64);
  const keys=await crypto.subtle.generateKey({name:"RSASSA-PKCS1-v1_5",modulusLength:2048,publicExponent:new Uint8Array([1,0,1]),hash:"SHA-256"},true,["sign","verify"]);
  const jwk=await crypto.subtle.exportKey("jwk",keys.publicKey);
  jwk.kid="test-key";
  const b64=(x)=>Buffer.from(x).toString("base64url");
  const create=async(overrides={})=>{
    const prefix=b64(JSON.stringify({alg:"RS256",kid:"test-key"}))+"."+b64(JSON.stringify({sub:"owner",iss:issuer,aud:[aud],exp:now/1000+60,...overrides}));
    return prefix+"."+b64(await crypto.subtle.sign("RSASSA-PKCS1-v1_5",keys.privateKey,new TextEncoder().encode(prefix)));
  };
  const env={ACCESS_ISSUER:issuer,ACCESS_AUD:aud};
  const fetchKeys=async(url)=>{assert.equal(url,issuer+"/cdn-cgi/access/certs");return Response.json({keys:[jwk]});};
  const valid=await create();
  assert.equal(await validAccess(valid,env,fetchKeys,now),true);
  assert.equal(await validAccess(await create({aud:["wrong"]}),env,fetchKeys,now),false);
  assert.equal(await validAccess(await create({iss:"https://bad.example.com"}),env,fetchKeys,now),false);
  assert.equal(await validAccess(await create({exp:now/1000-1}),env,fetchKeys,now),false);
  const parts=valid.split(".");
  const sig=Buffer.from(parts[2],"base64url");sig[0]^=1;
  parts[2]=b64(sig);
  assert.equal(await validAccess(parts.join("."),env,fetchKeys,now),false);
});
