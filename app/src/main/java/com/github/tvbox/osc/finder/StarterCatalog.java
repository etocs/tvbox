package com.github.tvbox.osc.finder;

import com.github.catvod.crawler.Spider;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/**
 * First-install subscription. All catalog operations are local. The bundled adapter
 * accepts opaque media IDs, never player URLs, scripts or extensions from a config.
 */
public final class StarterCatalog extends Spider {
    public static final String CONFIG_URL = "assets://default_config.json";
    public static final String NAME = "开放电影 · Blender";
    public static final String API = "builtin://open-movies";
    public static final String KEY = "tvbox_open_movies";

    private static final String HOST = "https://video.blender.org";
    private static final String CATEGORY = "动画短片";
    private static final List<Film> FILMS = Arrays.asList(
            new Film("3d95fb3d-c866-42c8-9db1-fe82f48ccb95", "春 · Spring",
                    "2019", "07:44", "Andy Goralczyk", "4.0", "studio.blender.org/projects/spring/pages/about/",
                    "牧羊女孩和小狗穿过冰封的山谷，唤醒沉睡的精灵，把春天带回大地。"),
            new Film("bf1f3fb5-b119-4f9f-9930-8e20e892b898", "大雄兔 · Big Buck Bunny",
                    "2008", "09:56", "Sacha Goedegebure", "3.0", "peach.blender.org/about/",
                    "一只温和的大兔子遇上三个爱捣乱的小家伙，决定给它们上一堂意想不到的课。"),
            new Film("0eb052d0-fd51-43e6-aa33-ecdbf77a5d40", "辛特尔 · Sintel",
                    "2010", "14:48", "Colin Levy", "3.0", "durian.blender.org/about/",
                    "少女辛特尔踏上旅程，寻找曾经救助、后来失散的小龙。")
    );

    private static final class Film {
        final String id;
        final String title;
        final JsonObject entry = new JsonObject();

        Film(String id, String title, String year, String duration, String director,
             String license, String source, String summary) {
            this.id = id;
            this.title = title;
            entry.addProperty("type_id", "1");
            entry.addProperty("type_name", CATEGORY);
            entry.addProperty("vod_id", id);
            entry.addProperty("vod_name", title);
            entry.addProperty("vod_year", year);
            entry.addProperty("vod_director", director);
            entry.addProperty("vod_pic", HOST + "/lazy-static/thumbnails/" + id + ".jpg");
            entry.addProperty("vod_remarks", duration + " · 开放电影");
            entry.addProperty("vod_content", summary + "\n© " + year + " Blender Foundation · CC BY "
                    + license + " · 原片未剪辑\nhttps://" + source
                    + "\nhttps://creativecommons.org/licenses/by/" + license + "/");
            entry.addProperty("vod_play_from", "高清 720p$$$省流 480p");
            entry.addProperty("vod_play_url", "正片$" + id + "-720$$$正片$" + id + "-480");
        }

        String url(int resolution) {
            return HOST + "/object-storage/web_videos/" + id + "-" + resolution + ".mp4";
        }
    }

    /** Fixed endpoints shared with the limited background availability check. */
    public static List<String> mediaUrls() {
        List<String> urls = new ArrayList<>();
        for (int quality : new int[]{720, 480}) {
            for (Film film : FILMS) urls.add(film.url(quality));
        }
        return Collections.unmodifiableList(urls);
    }

    @Override public String homeContent(boolean filter) {
        JsonObject home = page(FILMS);
        JsonArray categories = new JsonArray();
        JsonObject category = new JsonObject();
        category.addProperty("type_id", "1");
        category.addProperty("type_name", CATEGORY);
        categories.add(category);
        home.add("class", categories);
        return home.toString();
    }

    @Override public String homeVideoContent() {
        return page(FILMS).toString();
    }

    @Override public String categoryContent(String tid, String pg, boolean filter, HashMap<String, String> extend) {
        return page("1".equals(tid) && "1".equals(pg) ? FILMS : Collections.emptyList()).toString();
    }

    @Override public String searchContent(String key, boolean quick) {
        String term = key == null ? "" : key.trim().toLowerCase(Locale.ROOT);
        List<Film> matches = new ArrayList<>();
        for (Film film : FILMS) {
            if (!term.isEmpty() && film.title.toLowerCase(Locale.ROOT).contains(term)) matches.add(film);
        }
        return page(matches).toString();
    }

    @Override public String searchContent(String key, boolean quick, String pg) {
        return "1".equals(pg) ? searchContent(key, quick) : page(Collections.emptyList()).toString();
    }

    @Override public String detailContent(List<String> ids) {
        List<Film> matches = new ArrayList<>();
        for (Film film : FILMS) {
            if (ids != null && ids.contains(film.id)) matches.add(film);
        }
        return page(matches).toString();
    }

    @Override public String playerContent(String flag, String id, List<String> vipFlags) {
        for (Film film : FILMS) {
            for (int quality : new int[]{720, 480}) {
                if (!(film.id + "-" + quality).equals(id)) continue;
                JsonObject player = new JsonObject();
                player.addProperty("parse", 0);
                player.addProperty("jx", 0);
                player.addProperty("url", film.url(quality));
                return player.toString();
            }
        }
        return "";
    }

    private static JsonObject page(List<Film> films) {
        JsonObject result = new JsonObject();
        JsonArray list = new JsonArray();
        for (Film film : films) list.add(film.entry);
        result.addProperty("page", 1);
        result.addProperty("pagecount", 1);
        result.addProperty("limit", FILMS.size());
        result.addProperty("total", list.size());
        result.add("list", list);
        return result;
    }
}
