package com.github.tvbox.osc.api;

import org.junit.Test;
import static org.junit.Assert.*;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

public class StartupJarTest {
    @Test public void brokenFreshCacheCannotReenterCacheEvenOnNetworkFailure() {
        StartupJar jar = new StartupJar("https://example.test/a.jar", 500);
        assertTrue(jar.tryCache(false, true, false));
        assertFalse(jar.tryCache(false, true, false));
        assertFalse(jar.tryCache(true, true, true));
        assertTrue(jar.retry(499));
        assertFalse(jar.retry(499));
    }

    @Test public void expiredCacheOnlyAvailableAsFallbackUnlessExplicitlyRequested() {
        StartupJar jar = new StartupJar("source", 500);
        assertFalse(jar.tryCache(false, false, false));
        assertTrue(jar.tryCache(false, false, true));
        assertFalse(jar.tryCache(false, false, true));
        assertFalse(jar.retry(500));
        assertTrue(new StartupJar("source", 500).tryCache(true, false, false));
    }

    @Test public void pinnedContentIsCheckedEvenWithExplicitCachePreference() throws Exception {
        StartupJar jar = new StartupJar("source;md5;900150983CD24FB0D6963F7D28E17F72", 500);
        assertEquals("source", jar.url);
        assertTrue(jar.tryCache(true, false, false));
        File candidate = File.createTempFile("startup", ".jar");
        try {
            assertFalse(jar.matches(candidate));
            try (FileOutputStream out = new FileOutputStream(candidate)) {
                out.write("abc".getBytes(StandardCharsets.US_ASCII));
            }
            assertTrue(jar.matches(candidate));
            try (FileOutputStream out = new FileOutputStream(candidate, true)) {
                out.write('x');
            }
            assertFalse(jar.matches(candidate));
        } finally {
            candidate.delete();
        }
    }
}
