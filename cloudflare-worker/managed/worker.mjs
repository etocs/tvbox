const HOST = "tvbox.2020109.xyz";
const COOKIE = "__Host-tvbox";
const PAIR_SECONDS = 300;
const SESSION_SECONDS = 2592000;
const hex = (v,n) => typeof v === "string" && v.length === n && /^[a-f0-9]+$/.test(v);
const hash = async (v) => Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256",
  new TextEncoder().encode(v))), x=>x.toString(16).padStart(2,"0")).join("");
const random = () => Array.from(crypto.getRandomValues(new Uint8Array(32)),
  x=>x.toString(16).padStart(2,"0")).join("");
const cookie = (token,age) => COOKIE+"="+token+"; Path=/; Max-Age="+age+"; Secure; HttpOnly; SameSite=Strict";
const baseHeaders = {
  "Cache-Control":"no-store", "X-Content-Type-Options":"nosniff",
  "Referrer-Policy":"no-referrer", "X-Frame-Options":"DENY"
};
function json(status,data, headers={}) {
  return new Response(JSON.stringify(data), {status,headers:{...baseHeaders,
    "Content-Type":"application/json; charset=utf-8", ...headers}});
}
async function smallJSON(r) {
  if (!(r.headers.get("content-type")??"").toLowerCase().startsWith("application/json") || !r.body)
    throw new Error("body");
  const reader=r.body.getReader();
  let result = "";
  let size = 0;
  const decoder = new TextDecoder("utf-8",{fatal:true});
  try {
    for (;;) {
      const {done,value}=await reader.read();
      if (done) break;
      size+=value.byteLength;
      if (size>1024) { await reader.cancel(); throw new Error("body"); }
      result+=decoder.decode(value,{stream:true});
    }
  } finally { reader.releaseLock(); }
  const data=JSON.parse(result+decoder.decode());
  if (!data || typeof data!=="object" || Array.isArray(data)) throw new Error("body");
  return data;
}
async function clean(db,t) {
  await db.batch([db.prepare("DELETE FROM managed_devices WHERE expires<=?").bind(t),
    db.prepare("DELETE FROM managed_rate WHERE expires<=?").bind(t)]);
}
async function allow(request,db,path,t) {
  const n = Math.floor(t/60);
  if (path==="/v2/device/start") {
    const global = await db.prepare("SELECT count(*) AS count FROM managed_devices WHERE session IS NULL AND expires>?")
      .bind(t).first();
    if (global.count>=250) return false;
  }
  const ip=await hash(request.headers.get("CF-Connecting-IP")??"unknown");
  const key=path+":"+n+":"+ip;
  const row=await db.prepare("INSERT INTO managed_rate(slot,count,expires) VALUES(?,1,?) ON CONFLICT(slot) DO UPDATE SET count=count+1 WHERE count<10 RETURNING count")
    .bind(key,(n+2)*60).first();
  return !!row;
}
export async function releaseManifest(fetcher=fetch) {
  const release="https://github.com/etocs/tvbox/releases/";
  let target=new URL(release+"latest/download/update.json");
  for(let i=0;i<5;i++) {
    if(target.protocol!=="https:"||target.port||target.username||target.password||target.hash||
        !(target.hostname==="github.com" && target.pathname.startsWith("/etocs/tvbox/releases/")
          || ["release-assets.githubusercontent.com","objects.githubusercontent.com"].includes(target.hostname)))
      break;
    const r=await fetcher(target.href,{redirect:"manual",signal:AbortSignal.timeout(8000)});
    if([301,302,303,307,308].includes(r.status)){
      const location=r.headers.get("Location");
      if(r.body) await r.body.cancel();
      if(!location) break;
      target=new URL(location,target);
      continue;
    }
    if(!r.ok||!r.body) break;
    const reader=r.body.getReader();
    let size=0,value="";
    const decoder=new TextDecoder("utf-8",{fatal:true});
    try {
      while(true){
        const chunk=await reader.read();
        if(chunk.done) break;
        size+=chunk.value.byteLength;
        if(size>16384){await reader.cancel();return json(502,{error:"manifest_size"});}
        value+=decoder.decode(chunk.value,{stream:true});
      }
      const info=JSON.parse(value+decoder.decode());
      if(!Number.isSafeInteger(info?.versionCode)||info.versionCode<=0||typeof info.versionName!=="string"||
        !/^[0-9]{1,6}\.[0-9]{1,6}\.[0-9]{1,6}$/.test(info.versionName)||
        typeof info.sha256!=="string"||!/^[a-f0-9]{64}$/i.test(info.sha256)) break;
      const canonical=release+"download/v"+info.versionName+"/TVBox-"+info.versionName+"-arm-release.apk";
      if(!Array.isArray(info.apk)||!info.apk.includes(canonical)) break;
      return json(200,{versionCode:info.versionCode,versionName:info.versionName,sha256:info.sha256,
        changelog:typeof info.changelog==="string"?info.changelog.slice(0,1500):"",apk:[canonical]},
        {"Cache-Control":"public, max-age=120"});
    } finally {reader.releaseLock();}
  }
  return json(502,{error:"official_manifest_unavailable"});
}
async function handle(request,env) {
  const u=new URL(request.url);
  if (u.protocol!=="https:" || u.hostname!==HOST || u.port) return json(404,{error:"not_found"});
  const path=u.pathname;
  if (request.method==="GET" && path==="/update/latest.json" && !u.search) return releaseManifest();
  if (request.method==="GET" && path==="/") return new Response(HTML,{headers:{
    ...baseHeaders,"Content-Type":"text/html; charset=utf-8",
    "Content-Security-Policy":"default-src 'none'; script-src 'self'; style-src 'self'; connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'"
  }});
  if (request.method==="GET" && path==="/app.js") return new Response(JS,{headers:{...baseHeaders,"Content-Type":"text/javascript; charset=utf-8"}});
  if (request.method==="GET" && path==="/app.css") return new Response(CSS,{headers:{...baseHeaders,"Content-Type":"text/css; charset=utf-8"}});
  const db=env.TVBOX_DB;
  const t=Math.floor(Date.now()/1000);
  const onWeb=["/v2/web/pair","/v2/web/status","/v2/web/refresh","/v2/web/unpair"].includes(path);
  const onTv=["/v2/device/start","/v2/device/poll","/v2/device/ack","/v2/device/unpair"].includes(path);
  if ((!onWeb&&!onTv) || request.method!=="POST") return json(404,{error:"not_found"});
  if (onWeb && request.headers.get("Origin")!==u.origin) return json(403,{error:"origin"});
  let data;
  try {data=await smallJSON(request);} catch {return json(400,{error:"invalid_body"});}
  if (path==="/v2/web/pair") {
    if (!hex(data.code,32)) return json(400,{error:"invalid_code"});
    if (!await allow(request,db,path,t)) return json(429,{error:"rate"});
    const previous = request.headers.get("cookie")?.match(/(?:^|;\s*)__Host-tvbox=([a-f0-9]{64})(?:;|$)/)?.[1];
    if (previous && await db.prepare("SELECT 1 FROM managed_devices WHERE session=? AND expires>?").bind(await hash(previous),t).first())
      return json(409,{error:"already_bound"});
    const secret=random();
    const paired=await db.prepare("UPDATE managed_devices SET code=NULL,session=?,expires=? WHERE code=? AND session IS NULL AND join_until>? RETURNING device")
      .bind(await hash(secret),t+SESSION_SECONDS,await hash(data.code),t).first();
    if (!paired) return json(404,{error:"code_expired"});
    return json(200,{paired:true},{"Set-Cookie":cookie(secret,SESSION_SECONDS)});
  }
  if (onWeb) {
    const auth=request.headers.get("cookie")?.match(/(?:^|;\s*)__Host-tvbox=([a-f0-9]{64})(?:;|$)/)?.[1];
    if (!auth) return json(401,{error:"not_paired"});
    const session=await hash(auth);
    if (path==="/v2/web/unpair") {
      await db.prepare("DELETE FROM managed_devices WHERE session=?").bind(session).run();
      return json(200,{paired:false},{"Set-Cookie":cookie("",0)});
    }
    if (path==="/v2/web/refresh") {
      const cmd=crypto.randomUUID();
      const row=await db.prepare("UPDATE managed_devices SET cmd=?,cmd_until=?,outcome=NULL WHERE session=? AND expires>? AND last_seen>=? AND enabled=1 AND refreshing=0 AND (cmd_until<=? OR (cmd IS NULL AND outcome IS NOT NULL AND cmd_until<=?)) RETURNING cmd")
        .bind(cmd,t+120,session,t,t-45,t,t+90).first();
      return row ? json(200,{queued:true}) : json(409,{error:"not_available"});
    }
    const row=await db.prepare("SELECT version,enabled,refreshing,last_seen,sources,cmd,cmd_until,outcome FROM managed_devices WHERE session=? AND expires>?").bind(session,t).first();
    if (!row) return json(401,{error:"not_paired"});
    return json(200,{paired:true,online:row.last_seen>=t-45,version:row.version,
      discovery:!!row.enabled,refreshing:!!row.refreshing,sources:row.sources,lastSeen:row.last_seen,
      command:row.outcome??(row.cmd?(row.cmd_until>t?"queued":"expired"):null)});
  }
  const token=request.headers.get("authorization")?.match(/^Bearer ([a-f0-9]{64})$/)?.[1];
  if (!token) return json(401,{error:"device_auth"});
  const device=await hash(token);
  if (path==="/v2/device/start") {
    if (!hex(data.code,32)) return json(400,{error:"invalid_code"});
    if (!await allow(request,db,path,t)) return json(429,{error:"rate"});
    const created=await db.prepare("INSERT OR IGNORE INTO managed_devices(device,code,join_until,expires) SELECT ?,?,?,? WHERE (SELECT count(*) FROM managed_devices WHERE session IS NULL AND expires>?)<250 RETURNING device")
      .bind(device,await hash(data.code),t+PAIR_SECONDS,t+PAIR_SECONDS,t).first();
    return created ? json(200,{expiresIn:PAIR_SECONDS}) : json(409,{error:"already_exists"});
  }
  if (path==="/v2/device/unpair") {
    await db.prepare("DELETE FROM managed_devices WHERE device=?").bind(device).run();
    return json(200,{paired:false});
  }
  if (path==="/v2/device/ack") {
    if (typeof data.id!=="string" || !/^[a-f0-9-]{36}$/.test(data.id) ||
      !["accepted","rejected"].includes(data.result)) return json(400,{error:"invalid_command"});
    const row=await db.prepare("UPDATE managed_devices SET cmd=NULL,outcome=? WHERE device=? AND expires>? AND session IS NOT NULL AND cmd=? AND cmd_until>? RETURNING device")
      .bind(data.result,device,t,data.id,t).first();
    return row ? json(200,{ok:true}) : json(409,{error:"not_available"});
  }
  const version=typeof data.version==="string" && /^[a-z0-9.+-]{1,24}$/i.test(data.version)?data.version:"";
  const sources=Number.isSafeInteger(data.sources)?Math.max(0,Math.min(100000,data.sources)):0;
  const row=await db.prepare("UPDATE managed_devices SET version=?,enabled=?,refreshing=?,sources=?,last_seen=? WHERE device=? AND expires>? RETURNING session IS NOT NULL AS paired,cmd,cmd_until")
    .bind(version,data.enabled===true?1:0,data.refreshing===true?1:0,sources,t,device,t).first();
  if (!row) return json(401,{error:"device_auth"});
  return json(200,{paired:!!row.paired,command:row.paired && row.cmd && row.cmd_until>t?
    {id:row.cmd,action:"refresh_sources"}:null});
}
export default {
  async fetch(request,env) {
    try { return await handle(request,env); }
    catch { return json(503,{error:"temporarily_unavailable"}); }
  },
  async scheduled(event,env,ctx) { ctx.waitUntil(clean(env.TVBOX_DB,Math.floor(Date.now()/1000))); }
};
const HTML = `<!doctype html><html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="theme-color" content="#102b30"><title>TVBox · 远程管理</title><link rel="stylesheet" href="/app.css"></head>
<body><main>
<header><div class="eyebrow">TVBOX / REMOTE</div><h1>电视远程管理</h1><p>在手机或电脑上管理已绑定的 TVBox。</p></header>
<div id="notice" class="notice" role="status" aria-live="polite" hidden></div>
<section class="card" id="pair" aria-labelledby="pair-title"><span class="tag">新设备</span><h2 id="pair-title">连接这台电视</h2>
<ol class="steps"><li>在电视打开 <strong>设置 → 远程管理 → 统一网页配对</strong>。</li><li>用手机扫电视上的二维码，或输入电视上显示的配对码。</li></ol>
<form id="join"><label for="code">电视配对码</label><input id="code" autocomplete="off" autocapitalize="none" spellcheck="false" maxlength="39" required placeholder="XXXX-XXXX-XXXX-XXXX-XXXX-XXXX-XXXX-XXXX" aria-describedby="expiry"><p class="hint" id="expiry">配对码 5 分钟内有效，只能使用一次。不要转发给别人。</p><button type="submit" id="bind">绑定电视</button></form></section>
<section id="manage" hidden aria-labelledby="manage-title">
<div class="card"><div class="line"><h2 id="manage-title">我的电视</h2><span class="tag" id="online"></span></div><p class="hint" id="lastSeen"></p>
<div class="metrics"><div><span>版本</span><strong id="version">—</strong></div><div><span>可用片源</span><strong id="sources">—</strong></div><div><span>网页刷新权限</span><strong id="discovery">—</strong></div></div></div>
<div class="card"><h2>刷新片源</h2><p id="refreshHelp" class="hint"></p><p class="command" id="command" role="status"></p><button id="refresh">发送刷新命令</button> <button id="sync" class="secondary">更新状态</button></div>
<div class="foot"><p>只管理当前浏览器绑定的电视。</p><button id="unlink" class="plain">解除绑定</button></div></section>
</main><script src="/app.js" defer></script></body></html>`;
const CSS = `*{box-sizing:border-box}:root{color-scheme:light;--ink:#142d32;--teal:#08685d;--line:#d7e3df;--muted:#3e575a}body{margin:0;background:linear-gradient(160deg,#e2f1ec,#f3f6f7 55%);color:var(--ink);font:16px/1.6 system-ui,sans-serif;min-height:100vh}main{width:min(100% - 2rem,44rem);margin:0 auto;padding:clamp(1.7rem,6vw,4rem) 0}header{padding:0 .15rem 1rem}.eyebrow{font:700 .78rem system-ui;letter-spacing:.18em;color:var(--teal)}h1{font-size:clamp(2rem,6vw,3rem);line-height:1.13;margin:.55rem 0 .3rem}h2{font-size:1.29rem;line-height:1.3;margin:0 0 .6rem}p{margin:.4rem 0}header p,.hint,.foot{color:var(--muted)}.card,.notice{background:#fff;border:1px solid var(--line);border-radius:1rem;padding:clamp(1rem,4vw,1.8rem);margin:.85rem 0;box-shadow:0 4px 18px #162e2910}.notice{padding:.65rem 1rem;border-left:4px solid var(--teal)}.notice[data-error]{border-left-color:#a24d24}.tag{display:inline-block;border-radius:99px;padding:.15rem .65rem;background:#edf2f0;color:#344f51;font-weight:650;font-size:.83rem;margin-bottom:.45rem}.tag[data-online]{color:#075144;background:#d4f1e3}.line,.foot{display:flex;justify-content:space-between;align-items:baseline;gap:.7rem;flex-wrap:wrap}.steps{padding-left:1.3rem;margin:.5rem 0 1.1rem}.steps li{margin-bottom:.45rem}label{display:block;font-weight:650}input,button{font:inherit;min-height:44px;border-radius:.55rem}input{width:100%;padding:.55rem .65rem;border:1px solid #829a95;font-family:ui-monospace,monospace;margin:.2rem 0}button{cursor:pointer;border:1px solid transparent;padding:.47rem .85rem;background:var(--teal);color:#fff;font-weight:650;margin:.1rem .28rem .1rem 0}button.secondary{background:#e5efec;color:#194a44}button.plain{background:transparent;color:#7c372b;border-color:#d9bdb4}button:disabled{cursor:not-allowed;opacity:.62}button:focus-visible,input:focus-visible{outline:3px solid #915319;outline-offset:2px}.hint{font-size:.91rem}.metrics{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:.55rem;margin-top:1rem}.metrics div{background:#eff5f2;border-radius:.65rem;padding:.65rem;min-width:0}.metrics span,.metrics strong{display:block;overflow-wrap:anywhere}.metrics span{font-size:.8rem;color:var(--muted)}.command{min-height:1.55rem;font-weight:600}[hidden]{display:none!important}@media(max-width:340px){.metrics{grid-template-columns:1fr}}`;
const JS = `'use strict';
const by=id=>document.getElementById(id);
let busy=false, fetching=false, lastState=null, failures=0;
async function api(path,data={}) {
 const r=await fetch('/v2/web/'+path,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(data),signal:AbortSignal.timeout(9000)});
 return {status:r.status,data:await r.json()};
}
function msg(s,error=false){const el=by('notice');el.textContent=s;el.hidden=!s;el.toggleAttribute('data-error',error);}
function render(){
 const s=lastState;
 by('pair').hidden=!!s;by('manage').hidden=!s;by('bind').disabled=busy;
 if(!s)return;
 by('online').textContent=failures?'状态暂不可用':s.online?'在线':'离线';
 by('online').toggleAttribute('data-online',!failures&&s.online);
 by('lastSeen').textContent=s.lastSeen?'最近联络：'+new Date(s.lastSeen*1000).toLocaleString():'等待电视第一次联络';
 by('version').textContent=s.version||'—';
 by('sources').textContent=s.lastSeen?String(s.sources):'—';
 by('discovery').textContent=s.lastSeen?(s.discovery?'已开启':'未开启'):'—';
 by('command').textContent=s.refreshing?'电视报告正在刷新':({queued:'命令已排队，等待电视接收',accepted:'电视已接收命令，不代表片源已经更新',rejected:'电视未执行这条命令',expired:'电视未及时接收，命令已过期'})[s.command]||'暂无刷新命令';
 by('refreshHelp').textContent=failures?'暂时无法确认电视状态，请更新状态。':!s.online?'请确认电视联网，且 TVBox 正在运行。':!s.discovery?'请在电视上长按「远程管理」开启刷新权限，并确认订阅已启用。':'只向当前电视发送刷新请求，不影响其他设备。';
 by('refresh').disabled=busy||Boolean(failures)||!s.online||!s.discovery||s.refreshing||s.command==='queued';
 by('sync').disabled=fetching;by('unlink').disabled=busy;
}
async function update(){
 if(fetching)return;
 fetching=true;render();
 try{
  const r=await api('status');
  if(r.status===401){lastState=null;failures=0;}
  else if(r.status===200){lastState=r.data;failures=0;}
  else throw Error('status');
 }catch{failures++;if(!lastState)msg('暂时无法连接，稍后可重试。',true);}
 finally{fetching=false;render();}
}
async function act(path,data) {
 if(busy)return;
 busy=true;render();
 try {
  const r=await api(path,data);
  if(path==='pair'){
   if(r.status===200){by('code').value='';msg('绑定成功。');}
   else msg(r.status===429?'尝试过于频繁，请稍后重试。':r.status===409?'这个浏览器已经绑定电视。':'配对码不可用，请在电视重新生成。',true);
  }else if(path==='refresh'){
   msg(r.status===200?'刷新命令已排队。':'现在不能刷新，请查看电视状态后重试。',r.status!==200);
  }else if(path==='unpair'){
   if(r.status===200){lastState=null;msg('已解除绑定。');}
   else msg('未能解除绑定，请重试。',true);
  }
 }catch{msg('连接暂时不可用，请稍后重试。',true);}
 finally{busy=false;render();await update();}
}
by('join').addEventListener('submit',e=>{
 e.preventDefault();
 const code=by('code').value.toLowerCase().replace(/[\\s-]/g,'');
 if(!/^[a-f0-9]{32}$/.test(code)){msg('请输入电视上显示的完整配对码。',true);return;}
 act('pair',{code});
});
by('refresh').onclick=()=>act('refresh',{});
by('sync').onclick=()=>update();
by('unlink').onclick=()=>{if(window.confirm('解除这个浏览器和电视的绑定？'))act('unpair',{});};
const qrCode=location.hash.slice(1).toLowerCase();
if (/^[a-f0-9]{32}$/.test(qrCode)) {
 history.replaceState(null,'',location.pathname);
 by('code').value=qrCode;
 msg('已读取电视二维码，请点击「绑定电视」。');
}
update();setInterval(()=>{if(!document.hidden&&!busy&&lastState)update();},15000);`;
