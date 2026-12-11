package com.github.tvbox.osc.finder;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Test;
import static org.junit.Assert.*;

public class DiscoveryMergePolicyTest {
    @Test public void copiesOnlyHttpsDataCataloguesAndStripsOverrides() {
        JsonObject root = JsonParser.parseString("{"
                + "\"spider\":\"https://example.com/spider.jar\",\"hosts\":[],\"sites\":["
                + "{\"key\":\"safe\",\"name\":\"Safe\",\"type\":1,\"api\":\"https://example.com/catalog\",\"jar\":\"plugin.jar\"},"
                + "{\"key\":\"script\",\"type\":3,\"api\":\"https://example.com/script.js\"},"
                + "{\"key\":\"plaintext\",\"type\":0,\"api\":\"http://example.com/xml\"},"
                + "{\"key\":\"creds\",\"type\":1,\"api\":\"https://name:pass@example.com/\"},{}]}").getAsJsonObject();
        JsonObject sanitized = LocalSourceBuilder.dataOnlyConfig(root);
        assertEquals(1, sanitized.entrySet().size());
        assertEquals(1, sanitized.getAsJsonArray("sites").size());
        JsonObject kept = sanitized.getAsJsonArray("sites").get(0).getAsJsonObject();
        assertEquals("safe", kept.get("key").getAsString());
        assertFalse(kept.has("jar"));
    }
}
