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
async function handle(request,env) {
  const u=new URL(request.url);
  if (u.protocol!=="https:" || u.hostname!==HOST || u.port) return json(404,{error:"not_found"});
  const path=u.pathname;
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
      discovery:!!row.enabled,refreshing:!!row.refreshing,sources:row.sources,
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
const HTML = `<!doctype html><html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>TVBox 远程管理</title><link rel="stylesheet" href="/app.css"><main><h1>TVBox 远程管理</h1><section id="pair"><p>在电视打开「设置 → 远程管理 → 统一网页配对」，输入电视显示的一次性配对码。</p><form id="join"><label for="code">电视配对码</label><input id="code" autocomplete="off" autocapitalize="none" spellcheck="false" maxlength="39" required placeholder="XXXX-XXXX-XXXX-XXXX-XXXX-XXXX-XXXX-XXXX"><button type="submit">绑定电视</button></form></section><section id="manage" hidden><p id="device"></p><p id="command"></p><button id="refresh">刷新片源</button><button id="unlink">解除绑定</button></section><p id="notice" role="status"></p></main><script src="/app.js" defer></script></html>`;
const CSS = `body{font:16px system-ui,sans-serif;background:#f1f6fa;color:#182f44;margin:0}main{max-width:36rem;margin:8vh auto;padding:1.5rem;background:#fff;border-radius:1rem;box-shadow:0 8px 34px #193c5820}form{display:grid;gap:.7rem}button,input{font:inherit;padding:.65rem;border-radius:.4rem}button{color:white;background:#1b5278;border:0;margin-right:.4rem;cursor:pointer}button:disabled{opacity:.55;cursor:default}input{min-width:0;border:1px solid #879caa}#notice{color:#7b3513;min-height:1.25rem}`;
const JS = `'use strict';
const by=id=>document.getElementById(id);
let busy=false;
async function api(path,data={}) {
 const r=await fetch('/v2/web/'+path,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(data)});
 return {status:r.status, data:await r.json()};
}
function msg(s){by('notice').textContent=s;}
async function update(){
 try {
  const r=await api('status');
  if(r.status===401){by('pair').hidden=false;by('manage').hidden=true;return;}
  if(r.status!==200){msg('暂时无法读取状态。');return;}
  by('pair').hidden=true;by('manage').hidden=false;
  const s=r.data;
  by('device').textContent=(s.online?'电视在线':'电视离线')+(s.version?' · 版本 '+s.version:'')+' · '+s.sources+' 个可用片源';
  by('command').textContent=({queued:'刷新命令待接收',accepted:'电视已接收刷新命令',rejected:'电视未执行刷新命令',expired:'刷新命令已过期'})[s.command]|| (s.refreshing?'电视正在刷新':'');
  by('refresh').disabled=busy||!s.online||!s.discovery||s.refreshing||s.command==='queued';
 }catch{msg('连接暂时不可用。');}
}
by('join').addEventListener('submit',async e=>{
 e.preventDefault();if(busy)return;busy=true;
 try{
  const code=by('code').value.toLowerCase().replace(/[\\s-]/g,'');
  if(!/^[a-f0-9]{32}$/.test(code)){msg('请输入电视上显示的完整配对码。');return;}
  const r=await api('pair',{code});msg(r.status===200?'绑定成功。':r.status===429?'尝试过于频繁，请稍后重试。':'配对码不可用，请在电视重新生成。');
  if(r.status===200){by('code').value='';await update();}
 }catch{msg('连接暂时不可用。');}finally{busy=false;}
});
by('refresh').onclick=async()=>{if(busy)return;busy=true;by('refresh').disabled=true;try{
 msg((await api('refresh')).status===200?'命令已排队。':'现在不能刷新。请检查电视是否在线、是否开启自动找源。');
}catch{msg('连接暂时不可用。');}finally{busy=false;await update();}};
by('unlink').onclick=async()=>{if(busy||!window.confirm('解除本浏览器与电视的绑定？'))return;busy=true;try{
 msg((await api('unpair')).status===200?'已解除绑定。':'解除绑定失败。');
}catch{msg('连接暂时不可用。');}finally{busy=false;await update();}};
const qrCode=location.hash.slice(1).toLowerCase();
if (/^[a-f0-9]{32}$/.test(qrCode)) {
  history.replaceState(null,'',location.pathname);
  by('code').value=qrCode;
}
update();setInterval(()=>{if(!document.hidden&&!busy&&!by('manage').hidden)update();},20000);`;
