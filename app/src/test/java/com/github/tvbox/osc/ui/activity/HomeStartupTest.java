package com.github.tvbox.osc.ui.activity;

import com.github.tvbox.osc.bean.SourceBean;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.Test;
import static org.junit.Assert.*;

public class HomeStartupTest {
    private static SourceBean site(String key, int type) {
        SourceBean site = new SourceBean();
        site.setKey(key);
        site.setName(key);
        site.setType(type);
        site.setApi("https://" + key + ".test/");
        return site;
    }

    @Test public void directSourcesStartWithoutWaitingAndNeverRestartOnJarCompletion() {
        for (int type : new int[]{0, 1}) {
            HomeStartup startup = new HomeStartup();
            assertTrue(startup.startOnce(site("direct", type), false, false));
            assertFalse(startup.startOnce(site("other", 3), true, false));
        }
    }

    @Test public void pluginAndAutoLiveWaitForJar() {
        HomeStartup plugin = new HomeStartup();
        assertFalse(plugin.startOnce(site("plugin", 3), false, false));
        assertTrue(plugin.startOnce(site("plugin", 3), true, false));
        HomeStartup live = new HomeStartup();
        assertFalse(live.startOnce(site("direct", 1), false, true));
        assertTrue(live.startOnce(site("direct", 1), true, true));
        assertFalse(live.startOnce(site("direct", 1), true, true));
    }

    @Test public void backAndDestroyedActivityCannotReopenHome() {
        HomeStartup back = new HomeStartup();
        back.skipHome();
        assertTrue(back.isActive()); // plugin initialization can still finish
        assertFalse(back.startOnce(site("delayed", 3), true, true));
        HomeStartup destroyed = new HomeStartup();
        destroyed.cancel();
        assertFalse(destroyed.isActive());
        assertFalse(destroyed.startOnce(site("direct", 1), true, false));
    }

    @Test public void manualSwitchRequiresNonEmptyMatchingResult() {
        SourceBean chosen = site("new", 1);
        HomeSwitch pending = HomeSwitch.manual(chosen);
        assertNull(pending.confirmed("old", true));
        assertNull(pending.confirmed("new", false));
        assertFalse(pending.retry());
        assertSame(chosen, pending.confirmed("new", true));
    }

    @Test public void randomRetriesAreDistinctBoundedAndExcludeCurrentAndSearchOnlySites() {
        SourceBean current = site("current", 1);
        List<SourceBean> sites = new ArrayList<>(Arrays.asList(current, null, site("单搜", 0),
                site("plugin", 3), site("", 1)));
        assertNull(HomeSwitch.random(sites, current));
        for (int i = 0; i < 5; i++) sites.add(site("s" + i, i % 2));
        HomeSwitch pending = HomeSwitch.random(sites, current);
        Set<String> tried = new HashSet<>();
        do {
            String key = pending.candidate().getKey();
            assertTrue(key.matches("s[0-4]"));
            assertTrue(tried.add(key));
            assertNull(pending.confirmed(key, false));
        } while (pending.retry());
        assertEquals(3, tried.size());
        assertFalse(pending.retry());
    }

    @Test public void randomStopsAtLastAvailableCandidate() {
        SourceBean first = site("first", 0);
        SourceBean second = site("second", 1);
        HomeSwitch pending = HomeSwitch.random(Arrays.asList(first, second), first);
        assertSame(second, pending.candidate());
        assertFalse(pending.retry());
    }
}
