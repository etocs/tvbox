const TTL = 120_000, OFFLINE = 35_000;
const encoder = new TextEncoder();
const decoder = new TextDecoder();
const headers = {
  "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff",
  "Referrer-Policy": "no-referrer",
  "Content-Security-Policy": "default-src 'none'; script-src 'self'; connect-src 'self'; frame-ancestors 'none'; form-action 'none'; base-uri 'none'"
};
const reply = (data, status = 200, mime = "application/json") =>
  new Response(mime === "application/json" ? JSON.stringify(data) : data,
    {status, headers: {...headers, "Content-Type": mime + "; charset=utf-8"}});
const bad = (status, message) => reply({error:message}, status);
const tokenShape = /^[a-f0-9]{64}$/;
function sameToken(input, secret) {
  if (!tokenShape.test(input) || !secret || !tokenShape.test(secret)) return false;
  let diff = 0;
  for (let i = 0; i < 64; i++) diff |= input.charCodeAt(i) ^ secret.charCodeAt(i);
  return diff === 0;
}
const bytes = (b64) => Uint8Array.from(atob(b64.replace(/-/g, "+").replace(/_/g, "/")), c => c.charCodeAt(0));
let cache = {issuer:"", expires:0, keys:[]};
export async function validAccess(token, env, getKeys = fetch, now = Date.now()) {
  try {
    if (!token || token.length > 8192 || !/^https:\/\/[a-z0-9-]+\.cloudflareaccess\.com$/.test(env.ACCESS_ISSUER)
        || !env.ACCESS_AUD || !/^[a-f0-9]{64}$/.test(env.ACCESS_AUD)) return false;
    const parts = token.split(".");
    if (parts.length !== 3) return false;
    const h = JSON.parse(decoder.decode(bytes(parts[0]))), p = JSON.parse(decoder.decode(bytes(parts[1])));
    const current = Math.floor(now / 1000);
    if (h.alg !== "RS256" || typeof h.kid !== "string" || !h.kid || !p.sub
        || p.iss !== env.ACCESS_ISSUER || !Array.isArray(p.aud) || !p.aud.includes(env.ACCESS_AUD)
        || !Number.isFinite(p.exp) || p.exp <= current
        || (p.nbf !== undefined && (!Number.isFinite(p.nbf) || p.nbf > current + 10))) return false;
    if (cache.issuer !== p.iss || cache.expires <= now || !cache.keys.some(k => k.kid === h.kid)) {
      const res = await getKeys(p.iss + "/cdn-cgi/access/certs", {redirect:"manual"});
      if (!res.ok) return false;
      const {keys} = await res.json();
      if (!Array.isArray(keys)) return false;
      cache = {issuer:p.iss, expires:now+240_000, keys};
    }
    const jwk = cache.keys.find(k => k.kid === h.kid && k.kty === "RSA");
    if (!jwk) return false;
    const algorithm = {name:"RSASSA-PKCS1-v1_5", hash:"SHA-256"};
    const key = await crypto.subtle.importKey("jwk", jwk, algorithm, false, ["verify"]);
    return crypto.subtle.verify(algorithm, key, bytes(parts[2]), encoder.encode(parts[0] + "." + parts[1]));
  } catch { return false; }
}
async function smallJson(request) {
  if (!/^application\/json(?:\s*;|$)/i.test(request.headers.get("Content-Type") || "") || !request.body) throw Error();
  const stream = request.body.getReader();
  let data = "";
  const dec = new TextDecoder("utf-8", {fatal:true});
  let size = 0;
  try {
    while (true) {
      const {done, value} = await stream.read();
      if (done) break;
      size += value.length;
      if (size > 2048) throw Error();
      data += dec.decode(value, {stream:true});
    }
    return JSON.parse(data + dec.decode());
  } finally { await stream.cancel().catch(() => {}); }
}
const db = (env, sql, ...args) => env.DB.prepare(sql).bind(...args);
async function prune(env, now) {
  await db(env,"UPDATE commands SET state='expired' WHERE state IN ('queued','dispatched') AND created <= ?",now-TTL).run();
  await db(env,"DELETE FROM commands WHERE created < ?", now-86_400_000).run();
}
async function device(request, path, env, now) {
  if (!sameToken((request.headers.get("Authorization")||"").replace(/^Bearer /,""),env.DEVICE_TOKEN)
      || !(request.headers.get("Authorization")||"").startsWith("Bearer ")) return bad(401,"device_auth_required");
  if (request.method !== "POST" || (path !== "/v1/device/poll" && path !== "/v1/device/ack")) return bad(404,"not_found");
  let body;
  try { body = await smallJson(request); } catch { return bad(400,"invalid_body"); }
  if (!body || typeof body !== "object") return bad(400,"invalid_body");
  if (path.endsWith("/ack")) {
    if (typeof body.id !== "string" || !/^[a-f0-9-]{36}$/.test(body.id)
        || !["accepted","rejected"].includes(body.result)) return bad(400,"invalid_ack");
    const changed = await db(env,"UPDATE commands SET state=? WHERE id=? AND state='dispatched' AND created>?",body.result,body.id,now-TTL).run();
    return reply({acknowledged:changed.meta.changes === 1});
  }
  if (typeof body.version !== "string" || !/^[a-zA-Z0-9._-]{1,32}$/.test(body.version)
      || typeof body.enabled !== "boolean" || typeof body.refreshing !== "boolean"
      || !Number.isSafeInteger(body.sources) || body.sources < 0 || body.sources > 100000) return bad(400,"invalid_status");
  await prune(env,now);
  await db(env,"INSERT INTO device VALUES(1,?,?,?,?,?) ON CONFLICT(id) DO UPDATE SET seen=excluded.seen,version=excluded.version,enabled=excluded.enabled,refreshing=excluded.refreshing,sources=excluded.sources",now,body.version,+body.enabled,+body.refreshing,body.sources).run();
  const item = body.enabled ? await db(env,"UPDATE commands SET state='dispatched' WHERE id=(SELECT id FROM commands WHERE state='queued' AND created>? ORDER BY created LIMIT 1) RETURNING id",now-TTL).first() : null;
  return reply({command:item ? {id:item.id, action:"refresh_sources"} : null});
}
async function admin(request,path,env,now,verifyAccess) {
  if (!await verifyAccess(request.headers.get("Cf-Access-Jwt-Assertion"),env)) return bad(403,"access_required");
  if (request.method==="GET" && path==="/") return reply(panel,200,"text/html");
  if (request.method==="GET" && path==="/panel.js") return reply(js,200,"application/javascript");
  if (request.method==="GET" && path==="/v1/admin/status") {
    const row=await db(env,"SELECT seen,version,enabled,refreshing,sources FROM device WHERE id=1").first();
    const command=await db(env,"SELECT created,state FROM commands ORDER BY created DESC LIMIT 1").first();
    if (command && ["queued","dispatched"].includes(command.state) && command.created <= now-TTL) command.state="expired";
    return reply({online:!!row && now-row.seen<=OFFLINE, device:row, command});
  }
  if (request.method==="POST" && path==="/v1/admin/refresh") {
    if (request.headers.get("Origin")!==env.ADMIN_ORIGIN || request.headers.get("X-TVBox-Action")!=="refresh") return bad(403,"invalid_origin");
    await prune(env,now);
    const row=await db(env,"SELECT seen,enabled FROM device WHERE id=1").first();
    if (!row || now-row.seen>OFFLINE) return bad(409,"device_offline");
    if (!row.enabled) return bad(409,"discovery_disabled");
    const created=await db(env,"INSERT INTO commands(id,created,state) SELECT ?,?,'queued' WHERE NOT EXISTS(SELECT 1 FROM commands WHERE state IN ('queued','dispatched') OR created>?)",crypto.randomUUID(),now,now-30_000).run();
    return created.meta.changes===1 ? reply({queued:true},202) : bad(429,"busy");
  }
  return bad(404,"not_found");
}
export async function handle(request,env,{now=Date.now(),verifyAccess=validAccess}={}) {
  const url=new URL(request.url);
  try {
    if (url.origin===env.DEVICE_ORIGIN) return await device(request,url.pathname,env,now);
    if (url.origin===env.ADMIN_ORIGIN) return await admin(request,url.pathname,env,now,verifyAccess);
    return bad(404,"unknown_host");
  } catch { return bad(503,"temporarily_unavailable"); }
}
export default {fetch: (request,env) => handle(request,env)};
const panel="<!doctype html><html lang=zh-CN><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'><title>TVBox 异地管理</title><h1>TVBox 异地管理</h1><p><button id=status>更新网页状态</button> <button id=refresh disabled>刷新片源</button></p><pre aria-live=polite id=result></pre><script src=/panel.js defer></script></html>";
const js=`const result=document.getElementById("result"),refresh=document.getElementById("refresh");
const states={queued:"排队中",dispatched:"已送达盒子",accepted:"盒子已接收刷新请求",rejected:"盒子拒绝刷新",expired:"请求过期"};
async function status(){try{const response=await fetch("/v1/admin/status");if(!response.ok)throw Error();
const s=await response.json();refresh.disabled=!s.online||!s.device.enabled;
result.textContent=(s.online?"盒子在线":"盒子离线")+(s.device?"\\n版本："+s.device.version+"\\n已验证配置数："+s.device.sources+"\\n网页刷新权限："+(s.device.refreshing?"刷新中":(s.device.enabled?"已启用":"未启用")):"")+(s.command?"\\n上次操作："+states[s.command.state]:"");
}catch{refresh.disabled=true;result.textContent="无法更新状态，请确认 Access 已登录。";}}
document.getElementById("status").onclick=status;
refresh.onclick=async()=>{refresh.disabled=true;try{const r=await fetch("/v1/admin/refresh",{method:"POST",headers:{"X-TVBox-Action":"refresh"}});if(!r.ok)throw Error();await status();}catch{result.textContent="没有排队：盒子离线、未授权网页刷新或未启用订阅，或上次操作尚未结束。";}};
status();setInterval(status,5000);`;
