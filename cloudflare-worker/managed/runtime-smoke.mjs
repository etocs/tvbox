import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {randomBytes} from 'node:crypto';
import {Miniflare} from 'miniflare';

const script=readFileSync(new URL('./worker.mjs',import.meta.url),'utf8');
const site='https://tvbox.2020109.xyz';
const mf=new Miniflare({modules:true,script,compatibilityDate:'2026-06-01',
  d1Databases:{TVBOX_DB:'managed-smoke'}});
const token=()=>randomBytes(32).toString('hex');
const code=()=>randomBytes(16).toString('hex');
try {
  const db=await mf.getD1Database('TVBOX_DB');
  for(const q of readFileSync(new URL('./schema.sql',import.meta.url),'utf8').split(';').map(s=>s.trim()).filter(Boolean))
    await db.prepare(q).run();
  const post=async(path,data={},headers={})=>mf.dispatchFetch(site+'/v2/'+path,
    {method:'POST',headers:{'Content-Type':'application/json',...headers},body:JSON.stringify(data)});
  const web=(path,data={},session='',origin=site)=>post('web/'+path,data,{Origin:origin,Cookie:session});
  const tv=(path,t,data={})=>post('device/'+path,data,{Authorization:'Bearer '+t});
  const landing=await mf.dispatchFetch(site+'/');
  assert.equal(landing.status,200);
  assert.match(await landing.text(), /连接这台电视/);
  assert.equal((await mf.dispatchFetch('https://unrelated.example/')).status,404);
  const browserScript=await mf.dispatchFetch(site+'/app.js').then(r=>r.text());
  assert.doesNotThrow(()=>new Function(browserScript));
  assert.equal((await web('status')).status,401);
  assert.equal((await web('pair',{code:code()},'','https://unrelated.example')).status,403);
  const a=token(),b=token(),c1=code(),c2=code();
  assert.equal((await tv('start',a,{code:c1})).status,200);
  assert.equal((await tv('start',b,{code:c2})).status,200);
  assert.deepEqual(await tv('poll',a,{enabled:true,sources:8,version:'1.4.1'}).then(r=>r.json()),{paired:false,command:null});
  assert.equal((await tv('poll',token())).status,401);
  const competing=await Promise.all([web('pair',{code:c1}),web('pair',{code:c1})]);
  assert.deepEqual(competing.map(x=>x.status).sort(),[200,404]);
  const raw=competing.find(x=>x.status===200).headers.get('Set-Cookie');
  assert.match(raw,/Secure; HttpOnly; SameSite=Strict/);
  const s1=raw.split(';')[0];
  const s2=(await web('pair',{code:c2})).headers.get('Set-Cookie').split(';')[0];
  const pairedView=await web('status',{},s1).then(r=>r.json());
  assert.equal(pairedView.sources,8);
  assert.ok(pairedView.lastSeen>0);
  assert.equal((await web('status',{},s2).then(r=>r.json())).sources,0);
  assert.equal((await web('refresh',{},s2)).status,409);
  assert.equal((await web('refresh',{},s1,'https://unrelated.example')).status,403);
  assert.equal((await web('refresh',{},s1)).status,200);
  assert.equal((await web('refresh',{},s1)).status,409);
  const command=(await tv('poll',a,{enabled:true}).then(r=>r.json())).command;
  assert.equal(command.action,'refresh_sources');
  assert.equal((await tv('poll',b).then(r=>r.json())).command,null);
  assert.equal((await tv('ack',b,{id:command.id,result:'accepted'})).status,409);
  assert.equal((await tv('ack',a,{id:command.id,result:'accepted'})).status,200);
  assert.equal((await web('status',{},s1).then(r=>r.json())).command,'accepted');
  assert.equal((await web('unpair',{},s1)).status,200);
  assert.equal((await web('status',{},s1)).status,401);
  assert.equal((await tv('poll',a)).status,401);
  assert.equal((await web('status',{},s2)).status,200);
  assert.equal((await tv('unpair',b)).status,200);
  assert.equal((await web('status',{},s2)).status,401);
  const c=token(), c3=code();
  await tv('start',c,{code:c3});
  await db.prepare("UPDATE managed_devices SET join_until=0,expires=0").run();
  assert.equal((await web('pair',{code:c3})).status,404);
  assert.equal((await tv('poll',c)).status,401);
  let blocked=false;
  for(let i=0;i<12;i++) if((await web('pair',{code:code()})).status===429) blocked=true;
  assert.ok(blocked);
  console.log('workerd + D1: pairing, concurrent replay, device isolation, same-origin checks, refresh/ACK, expiry, revocation and attempt limit passed.');
} finally {await mf.dispose();}
