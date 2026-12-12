package com.github.tvbox.osc.util;

import com.github.tvbox.osc.bean.Movie;
import com.github.tvbox.osc.bean.MovieSort;

import java.net.URI;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Filters identifiable catalogue entries and routes, never changes the source provider. */
public final class ContentFilter {
    private static final Pattern FORMAT = Pattern.compile("\\p{Cf}");
    private static final Pattern EXPLICIT = Pattern.compile(
            "色情|成人(?:视频|視頻|影片|影视|影視|频道|頻道|漫画|漫畫|专区|專區)|擦[边邊](?:视频|視頻|直播|写真|寫真|专区|專區)?|"
            + "(?:^|[^a-z0-9])(?:porn(?:hub|ography)?|xvideos|xnxx|hentai|nsfw)(?:[^a-z0-9]|$)");
    private static final Pattern EXPLICIT_CATEGORY = Pattern.compile(
            "^(?:成人|成人[区區]|成人(?:专栏|專欄)|情色(?:影片|电影|電影|频道|頻道)?|三[级級]片|福利姬|性感(?:写真|寫真)|adult(?:[ _-]+(?:content|only|channel|movies|film))?|xxx)(?:[ _-]*(?:18\\+|\\(18\\+\\)))?$");
    private static final Pattern EDUCATIONAL = Pattern.compile(
            "(?:色情|成人(?:影视|影視)|情色|三[级級]片).{0,8}(?:研究|史|调查|調查|教育|治理|识别|識別|过滤|過濾|危害|专题纪录片|專題紀錄片)"
            + "|(?:反|抵制|打击|打擊|防范|防範|拒绝|拒絕)(?:[软軟])?色情|(?:anti[- _]?porn|pornography (?:study|prevention))");

    private ContentFilter() {}

    static String normalize(String value) {
        if (value == null) return "";
        return FORMAT.matcher(Normalizer.normalize(value, Normalizer.Form.NFKC))
                .replaceAll("").toLowerCase(Locale.ROOT).trim();
    }

    public static boolean blockTitle(String value) {
        String s = normalize(value);
        return !EDUCATIONAL.matcher(s).find() && (EXPLICIT.matcher(s).find() || EXPLICIT_CATEGORY.matcher(s).matches());
    }

    public static boolean blockCategory(String value) {
        String s = normalize(value);
        for (String label : s.split("[/|,，、;；]")) {
            if (blockTitle(label)) return true;
        }
        return false;
    }

    public static boolean blockUrl(String input) {
        if (input == null || input.isEmpty()) return false;
        try {
            // A query may contain arbitrary tokens or the title of an unrelated search.
            URI uri = URI.create(input.trim());
            if (uri.isOpaque()) return false;
            String address = normalize(uri.getHost()) + "/" + normalize(uri.getPath());
            return EXPLICIT.matcher(address).find();
        } catch (IllegalArgumentException invalid) { return false; }
    }

    public static boolean blockRoute(String name, String url) {
        return blockTitle(name) || blockUrl(url);
    }

    public static List<MovieSort.SortData> keepCategories(List<MovieSort.SortData> entries) {
        if (entries == null) return null;
        List<MovieSort.SortData> retained = new ArrayList<>(entries.size());
        for (MovieSort.SortData entry : entries)
            if (entry != null && !blockCategory(entry.name)) retained.add(entry);
        return retained;
    }

    public static List<Movie.Video> keepVideos(List<Movie.Video> entries) {
        if (entries == null) return null;
        List<Movie.Video> retained = new ArrayList<>(entries.size());
        for (Movie.Video video : entries) {
            if (video == null || blockTitle(video.name) || blockCategory(video.type)) continue;
            if (video.urlBean != null && video.urlBean.infoList != null) {
                List<Movie.Video.UrlBean.UrlInfo> routes = new ArrayList<>();
                boolean hadRoutes = !video.urlBean.infoList.isEmpty();
                for (Movie.Video.UrlBean.UrlInfo route : video.urlBean.infoList) {
                    if (route == null || blockTitle(route.flag)) continue;
                    if (route.urls == null || route.urls.isEmpty()) { routes.add(route); continue; }
                    String[] raw = route.urls.split("#");
                    List<String> kept = new ArrayList<>();
                    for (String item : raw) {
                        String[] pair = item.split("\\$", 2);
                        String url = pair.length == 2 ? pair[1] : pair[0];
                        String title = pair.length == 2 ? pair[0] : null;
                        if (!blockRoute(title, url)) kept.add(item);
                    }
                    if (kept.isEmpty()) continue;
                    if (kept.size() != raw.length) {
                        StringBuilder joined = new StringBuilder();
                        for (String item : kept) {
                            if (joined.length() > 0) joined.append('#');
                            joined.append(item);
                        }
                        route.urls = joined.toString();
                        // Rebuilt by the common VOD parser from the retained raw routes.
                        route.beanList = null;
                    }
                    routes.add(route);
                }
                if (hadRoutes && routes.isEmpty()) continue;
                video.urlBean.infoList = routes;
            }
            retained.add(video);
        }
        return retained;
    }
}
