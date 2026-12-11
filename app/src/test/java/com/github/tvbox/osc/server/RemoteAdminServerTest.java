package com.github.tvbox.osc.server;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class RemoteAdminServerTest {
    private RemoteAdminServer server;
    private final AtomicBoolean enabled = new AtomicBoolean();
    private final AtomicInteger refreshes = new AtomicInteger();

    @Before public void start() throws Exception {
        server = new RemoteAdminServer(0, new RemoteAdminServer.Actions() {
            public String statusJson() { return "{\"ok\":true}"; }
            public boolean refreshSources() {
                if (!enabled.get()) return false;
                refreshes.incrementAndGet();
                return true;
            }
        });
        server.start(2000, true);
    }

    @After public void stop() { if (server != null) server.stop(); }

    private int request(String method, String path, String key) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + server.getListeningPort() + path).openConnection();
        try {
            c.setRequestMethod(method);
            c.setConnectTimeout(2000);
            c.setReadTimeout(2000);
            if (key != null) c.setRequestProperty("Authorization", "Bearer " + key);
            return c.getResponseCode();
        } finally { c.disconnect(); }
    }

    @Test public void restrictsMethodsRoutesAndPairing() throws Exception {
        String key = server.localPairingKey();
        assertEquals(200, request("GET", "/", null));
        assertEquals(401, request("GET", "/v1/status", null));
        assertEquals(401, request("GET", "/v1/status", "wrong"));
        assertEquals(200, request("GET", "/v1/status", key));
        assertEquals(404, request("GET", "/v1/refresh", key));
        assertEquals(404, request("GET", "/file/", key));
        assertEquals(404, request("POST", "/action", key));
        assertEquals(401, request("POST", "/v1/refresh", null));
        assertEquals(403, request("POST", "/v1/refresh", key));
        assertEquals(0, refreshes.get());
        enabled.set(true);
        assertEquals(202, request("POST", "/v1/refresh", key));
        assertEquals(403, request("POST", "/v1/refresh", key));
        assertEquals(1, refreshes.get());
    }
}
