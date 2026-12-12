package com.github.tvbox.osc.viewmodel;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import org.junit.Test;
import static org.junit.Assert.*;

public class HomeLoadTest {
    @Test public void categoriesUnlockBeforeRecommendations() {
        HomeLoadGate gate = new HomeLoadGate();
        int request = gate.begin();
        assertFalse(gate.canEnrich(request));
        assertTrue(gate.complete(request,true));
        assertTrue(gate.canEnrich(request));
        assertFalse(gate.complete(request,false));
    }

    @Test public void timeoutAndSourceSwitchNeverApplyLateReplies() {
        HomeLoadGate gate = new HomeLoadGate();
        int slow = gate.begin();
        assertTrue(gate.complete(slow,false));
        assertFalse(gate.complete(slow,true));
        assertFalse(gate.canEnrich(slow));

        int old = gate.begin();
        assertTrue(gate.complete(old,true));
        int current = gate.begin();
        assertFalse(gate.canEnrich(old));
        assertFalse(gate.complete(old,true));
        assertTrue(gate.complete(current,true));
        assertTrue(gate.canEnrich(current));
    }

    @Test public void fastResponseAndSlowResponseRespectSeparateBudget() throws Exception {
        try (ServerSocket server = new ServerSocket(0,8,InetAddress.getByName("127.0.0.1"))) {
            CountDownLatch release = new CountDownLatch(1);
            String root = "http://127.0.0.1:" + server.getLocalPort();
            Thread endpoint = new Thread(() -> {
                try (Socket fast = server.accept()) {
                    fast.getInputStream().read(new byte[1024]);
                    fast.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nOK")
                            .getBytes(StandardCharsets.US_ASCII));
                    fast.getOutputStream().flush();
                } catch (IOException ignored) { return; }
                try (Socket slow = server.accept()) {
                    slow.getInputStream().read(new byte[1024]);
                    release.await(5, TimeUnit.SECONDS);
                } catch (IOException ignored) {
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            endpoint.setDaemon(true);
            endpoint.start();
            OkHttpClient client = new OkHttpClient.Builder().proxy(java.net.Proxy.NO_PROXY).build();
            assertEquals("OK",HomeTransport.fetch(client,new Request.Builder().url(root+"/fast").build(),2000));
            long started = System.nanoTime();
            try {
                HomeTransport.fetch(client,new Request.Builder().url(root+"/slow").build(),350);
                fail("Slow response was not bounded");
            } catch (IOException expected) {
                long millis=TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-started);
                assertTrue("duration " + millis,millis>=200 && millis<3000);
            } finally { release.countDown(); }
        }
    }
}
