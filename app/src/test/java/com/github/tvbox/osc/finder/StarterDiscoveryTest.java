package com.github.tvbox.osc.finder;

import android.content.SharedPreferences;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Test;
import static org.junit.Assert.*;

public class StarterDiscoveryTest {
    private final Map<String, Object> values = new HashMap<>();
    private final ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1);
    private final SharedPreferences prefs = preferences();
    private static final String BASE = "https://video.blender.org/object-storage/web_videos/";

    @After public void shutdown() {
        executor.shutdownNow();
    }

    @Test public void freshInstallEnablesLocalOnlyAndNeverReinstallsOnRestart() {
        assertTrue(StarterDiscovery.initialize(prefs, 10L, 10L));
        assertTrue(StarterDiscovery.enabled(prefs));
        assertFalse(StarterDiscovery.remoteAllowed(prefs));
        assertFalse(StarterDiscovery.initialize(prefs, 10L, 10L));
    }

    @Test public void upgradeOrUnknownInstallDoesNotGrantNetworkPermission() {
        assertFalse(StarterDiscovery.initialize(prefs, 10L, 20L));
        assertFalse(StarterDiscovery.enabled(prefs));
        values.clear();
        assertFalse(StarterDiscovery.initialize(prefs, 0L, 0L));
        assertFalse(StarterDiscovery.enabled(prefs));
    }

    @Test public void explicitChoiceSurvivesReinstallMetadataAndUpgrade() {
        for (boolean saved : new boolean[] {true, false}) {
            values.put("enabled", saved);
            assertFalse(StarterDiscovery.initialize(prefs, 10L, 10L));
            assertFalse(StarterDiscovery.initialize(prefs, 10L, 20L));
            assertEquals(saved, StarterDiscovery.enabled(prefs));
            assertFalse(StarterDiscovery.remoteAllowed(prefs));
        }
    }

    @Test public void startOnceAndRevokeRemoteBeforeQueuedJobCanRun() throws Exception {
        CountDownLatch hold = new CountDownLatch(1);
        CountDownLatch busy = new CountDownLatch(1);
        executor.execute(() -> {
            busy.countDown();
            try { hold.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        });
        assertTrue(busy.await(3, TimeUnit.SECONDS));
        AtomicInteger notices = new AtomicInteger();
        StarterDiscovery task = new StarterDiscovery(prefs, executor, notices::incrementAndGet, () -> true);
        task.setEnabled(true);
        task.start();
        assertEquals(1, executor.getQueue().size());
        assertFalse(task.requestRemote());
        task.setRemoteAllowed(true);
        assertTrue(task.requestRemote());
        assertFalse(task.requestRemote());
        task.setRemoteAllowed(false);
        assertFalse(task.requestRemote());
        hold.countDown();
        executor.submit(() -> {}).get(3, TimeUnit.SECONDS);
        assertEquals(0, notices.get());
        task.setRemoteAllowed(true);
        task.setEnabled(false);
        task.setEnabled(true);
        assertFalse(StarterDiscovery.remoteAllowed(prefs));
        task.stop();
    }

    @Test public void noProbeAfterUserDisablesOrRemovesDefaultSubscription() {
        StarterDiscovery task = new StarterDiscovery(prefs, executor, () -> fail(), () -> false);
        task.setEnabled(true);
        task.setRemoteAllowed(true);
        assertFalse(task.requestRemote());
        task.stop();
    }

    @Test public void noRetryStormEvenWithStaleCacheOrClockChange() {
        long now = 900_000_000L;
        assertEquals(8_000L, StarterDiscovery.delayMs(now, 0, 0));
        assertEquals(8_000L, StarterDiscovery.delayMs(now, now + 1, 0));
        assertEquals(15 * 60_000L, StarterDiscovery.delayMs(now, now, 1));
        assertEquals(59 * 60_000L, StarterDiscovery.delayMs(now, now - 60_000L, now - 60_000L));
    }

    @Test public void ignoresUnknownHostsNonHttpsCredentialsAndQueryStrings() {
        assertFalse(StarterDiscovery.probe(Arrays.asList(null, "http://video.blender.org/a.mp4",
                "https://thirdparty.example/object-storage/web_videos/x.mp4",
                "https://u:p@video.blender.org/object-storage/web_videos/x.mp4",
                BASE + "x.mp4?key=example", BASE + "x.mp4#test", BASE + "x.jar",
                BASE + "../x.mp4"), url -> { throw new AssertionError(url); }));
    }

    @Test public void boundedProbeCanRecoverFromSingleFailureAndStopsOnSuccess() {
        AtomicInteger attempts = new AtomicInteger();
        assertTrue(StarterDiscovery.probe(StarterCatalog.mediaUrls(), url -> {
            assertEquals("video.blender.org", url.host());
            if (attempts.incrementAndGet() == 1) throw new IOException("offline");
            return true;
        }));
        assertEquals(2, attempts.get());
        attempts.set(0);
        assertFalse(StarterDiscovery.probe(StarterCatalog.mediaUrls(), url -> attempts.incrementAndGet() > 2));
        assertEquals(2, attempts.get());
        attempts.set(0);
        assertTrue(StarterDiscovery.probe(StarterCatalog.mediaUrls(), url -> attempts.incrementAndGet() == 1));
        assertEquals(1, attempts.get());
    }

    private SharedPreferences preferences() {
        ClassLoader cl = getClass().getClassLoader();
        SharedPreferences.Editor editor = (SharedPreferences.Editor) Proxy.newProxyInstance(cl,
                new Class[] {SharedPreferences.Editor.class}, (self, method, args) -> {
                    if ("apply".equals(method.getName())) return null;
                    if (method.getName().startsWith("put")) {
                        values.put((String) args[0], args[1]);
                        return self;
                    }
                    throw new AssertionError(method);
                });
        return (SharedPreferences) Proxy.newProxyInstance(cl, new Class[] {SharedPreferences.class},
                (self, method, args) -> {
                    switch (method.getName()) {
                        case "contains": return values.containsKey(args[0]);
                        case "edit": return editor;
                        case "getBoolean":
                        case "getLong": return values.containsKey(args[0]) ? values.get(args[0]) : args[1];
                        default: throw new AssertionError(method);
                    }
                });
    }
}
