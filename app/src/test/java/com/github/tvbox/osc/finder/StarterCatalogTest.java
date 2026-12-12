package com.github.tvbox.osc.finder;

import com.github.tvbox.osc.bean.AbsJson;
import com.github.tvbox.osc.bean.AbsSortJson;
import com.github.tvbox.osc.bean.Movie;
import com.github.tvbox.osc.util.ContentFilter;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.*;

public class StarterCatalogTest {
    private final StarterCatalog catalog = new StarterCatalog();
    private final Gson gson = new Gson();

    @Test public void assetUsesOnlyTheInProcessProvider() throws Exception {
        Path path = Paths.get("src/main/assets", StarterCatalog.CONFIG_URL.substring("assets://".length()));
        if (!Files.exists(path)) path = Paths.get("app").resolve(path);
        JsonObject config = JsonParser.parseString(new String(Files.readAllBytes(path), "UTF-8")).getAsJsonObject();
        assertEquals(StarterCatalog.NAME, config.get("name").getAsString());
        assertFalse(config.has("spider"));
        assertEquals(1, config.getAsJsonArray("sites").size());
        JsonObject site = config.getAsJsonArray("sites").get(0).getAsJsonObject();
        assertEquals(StarterCatalog.KEY, site.get("key").getAsString());
        assertEquals(StarterCatalog.API, site.get("api").getAsString());
        assertEquals(3, site.get("type").getAsInt());
        assertFalse(site.has("jar"));
        assertFalse(site.has("ext"));
        assertEquals(0, config.getAsJsonArray("parses").size());
    }

    @Test public void homeToPlayerUsesOnlyTheApprovedEndpoints() {
        String home = catalog.homeContent(true);
        String category = gson.fromJson(home, AbsSortJson.class).toAbsSortXml().classes.sortList.get(0).id;
        List<Movie.Video> films = videos(catalog.categoryContent(category, "1", false, null));
        assertEquals(3, films.size());
        assertEquals(films.size(), videos(home).size());
        assertEquals(films.size(), videos(catalog.homeVideoContent()).size());
        assertTrue(videos(catalog.categoryContent(category, "2", false, null)).isEmpty());
        Set<String> seen = new HashSet<>();
        for (Movie.Video film : films) {
            Movie.Video detail = videos(catalog.detailContent(Collections.singletonList(film.id))).get(0);
            assertEquals(film.name, detail.name);
            assertTrue(detail.des.contains("Blender Foundation"));
            assertTrue(detail.des.contains("creativecommons.org/licenses/by/"));
            assertTrue(detail.pic.startsWith("https://video.blender.org/lazy-static/thumbnails/"));
            assertEquals(2, detail.urlBean.infoList.size());
            for (Movie.Video.UrlBean.UrlInfo line : detail.urlBean.infoList) {
                assertTrue(line.urls.startsWith("正片$"));
                String player = catalog.playerContent(line.flag, line.urls.substring("正片$".length()), null);
                JsonObject result = JsonParser.parseString(player).getAsJsonObject();
                assertEquals(0, result.get("parse").getAsInt());
                assertEquals(0, result.get("jx").getAsInt());
                String url = result.get("url").getAsString();
                assertTrue(url.matches("https://video[.]blender[.]org/object-storage/web_videos/[a-f0-9-]{36}-(720|480)[.]mp4"));
                assertTrue(seen.add(url));
            }
        }
        assertEquals(new HashSet<>(StarterCatalog.mediaUrls()), seen);
        assertEquals(6, seen.size());
    }

    @Test public void searchIsLocalAndUnknownIdsDoNotFallThroughToArbitraryUrls() {
        assertEquals(1, videos(catalog.searchContent("辛特尔", true)).size());
        assertEquals(1, videos(catalog.searchContent("  SpRiNg ", false, "1")).size());
        assertTrue(videos(catalog.searchContent("Spring", false, "2")).isEmpty());
        assertTrue(videos(catalog.searchContent(null, false)).isEmpty());
        assertTrue(videos(catalog.detailContent(Collections.singletonList("unknown"))).isEmpty());
        assertEquals("", catalog.playerContent("", "https://outside.invalid/video.mp4", null));
        assertEquals("", catalog.playerContent("", null, null));
    }

    private List<Movie.Video> videos(String json) {
        return ContentFilter.keepVideos(gson.fromJson(json, AbsJson.class).toAbsXml().movie.videoList);
    }
}
