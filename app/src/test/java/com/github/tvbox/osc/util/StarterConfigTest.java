package com.github.tvbox.osc.util;

import com.github.tvbox.osc.bean.ConfigBean;
import com.github.tvbox.osc.finder.StarterCatalog;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;

public class StarterConfigTest {
    @Test public void disabledStarterIsNeverEligibleEvenWhenSavedAsHome() {
        ConfigBean starter = new ConfigBean(StarterCatalog.NAME, StarterCatalog.CONFIG_URL);
        ConfigBean manual = new ConfigBean("手动", "https://example.org/catalog.json");
        List<ConfigBean> configs = Arrays.asList(starter, manual);
        assertSame(manual, ConfigManager.enabledConfigs(configs, manual.id).get(0));
        assertSame(starter, ConfigManager.enabledConfigs(configs, starter.id).get(0));
        starter.enabled = false;
        assertEquals(Collections.singletonList(manual), ConfigManager.enabledConfigs(configs, starter.id));
        manual.enabled = false;
        assertTrue(ConfigManager.enabledConfigs(configs, starter.id).isEmpty());
        assertTrue(ConfigManager.enabledConfigs(Collections.emptyList(), starter.id).isEmpty());
    }
}
