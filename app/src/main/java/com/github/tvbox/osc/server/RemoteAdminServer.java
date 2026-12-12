package com.github.tvbox.osc.server;

import java.io.IOException;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import fi.iki.elonen.NanoHTTPD;

/** Narrow application-management origin, deliberately separate from the media/legacy server. */
public final class RemoteAdminServer extends NanoHTTPD {
    public static final int PORT = 9988;
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final long SESSION_NS = TimeUnit.HOURS.toNanos(1);
    private static final long REFRESH_GAP_NS = TimeUnit.SECONDS.toNanos(30);
    private final long startedAt = System.nanoTime();
    private final String secret;
    private final Actions actions;
    private long lastRefresh;
    private boolean refreshed;

    public interface Actions {
        String statusJson();
        boolean refreshSources();
    }

    public RemoteAdminServer(Actions actions) {
        this(PORT, actions);
    }

    RemoteAdminServer(int port, Actions actions) {
        super("127.0.0.1", port);
        this.actions = actions;
        byte[] bytes = new byte[24];
        new SecureRandom().nextBytes(bytes);
        StringBuilder key = new StringBuilder();
        for (byte b : bytes) key.append(String.format(Locale.ROOT, "%02x", b & 255));
        this.secret = key.toString();
    }

    public String localPairingKey() { return secret; }
    public boolean expired() { return System.nanoTime() - startedAt >= SESSION_NS; }

    @Override public Response serve(IHTTPSession request) {
        String path = request.getUri();
        if (expired()) return response(Response.Status.FORBIDDEN, "text/plain", "Session expired");
        if (Method.GET.equals(request.getMethod()) && "/".equals(path)) {
            return response(Response.Status.OK, "text/html", PANEL);
        }
        boolean status = Method.GET.equals(request.getMethod()) && "/v1/status".equals(path);
        boolean refresh = Method.POST.equals(request.getMethod()) && "/v1/refresh".equals(path);
        if (!status && !refresh) return response(Response.Status.NOT_FOUND, "text/plain", "Not found");
        String header = request.getHeaders().get("authorization");
        byte[] expected = ("Bearer " + secret).getBytes(UTF8);
        if (header == null || !MessageDigest.isEqual(expected, header.getBytes(UTF8))) {
            return response(Response.Status.UNAUTHORIZED, "text/plain", "Pairing key required");
        }
        if (status) return response(Response.Status.OK, "application/json", actions.statusJson());
        String contentLength = request.getHeaders().get("content-length");
        if (request.getHeaders().containsKey("transfer-encoding")
                || (contentLength != null && !"0".equals(contentLength))) {
            return response(Response.Status.BAD_REQUEST, "text/plain", "Empty body required");
        }
        return refresh();
    }

    private synchronized Response refresh() {
        long now = System.nanoTime();
        if (refreshed && now - lastRefresh < REFRESH_GAP_NS) {
            return response(Response.Status.FORBIDDEN, "text/plain", "Wait 30 seconds before requesting again");
        }
        if (!actions.refreshSources()) {
            return response(Response.Status.FORBIDDEN, "text/plain", "Allow remote refresh on the TV and enable the default subscription first");
        }
        refreshed = true;
        lastRefresh = now;
        return response(Response.Status.ACCEPTED, "application/json", "{\"queued\":true}");
    }

    private static Response response(Response.Status status, String type, String text) {
        Response res = newFixedLengthResponse(status, type + "; charset=utf-8", text);
        res.addHeader("Cache-Control", "no-store");
        res.addHeader("X-Content-Type-Options", "nosniff");
        res.addHeader("Referrer-Policy", "no-referrer");
        res.addHeader("Content-Security-Policy", "default-src 'none'; script-src 'unsafe-inline'; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'");
        return res;
    }

    private static final String PANEL = "<!doctype html><html lang='zh-CN'><meta charset='utf-8'>"
            + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
            + "<title>TVBox 远程管理</title><h1>TVBox 远程管理</h1>"
            + "<label>电视上显示的配对码 <input id='key' type='password' autocomplete='off' maxlength='48'></label>"
            + "<p><button id='status'>查看状态</button> <button id='refresh'>检查默认订阅</button></p>"
            + "<pre id='out' aria-live='polite'></pre><script>"
            + "const el=id=>document.getElementById(id);"
            + "async function req(path,method){try{const r=await fetch(path,{method,redirect:'error',cache:'no-store',headers:{Authorization:'Bearer '+el('key').value.trim()}});"
            + "el('out').textContent=r.status+' '+await r.text();}catch(e){el('out').textContent='连接失败';}}"
            + "el('status').onclick=()=>req('/v1/status','GET');"
            + "el('refresh').onclick=()=>req('/v1/refresh','POST');</script></html>";
}
