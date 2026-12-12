package com.github.tvbox.osc.update;

import java.util.Arrays;
import java.util.List;
import okhttp3.HttpUrl;

/** Only the published etocs/tvbox release may provide update metadata or APKs. */
final class OfficialRelease {
    static final String GITHUB = "https://github.com/etocs/tvbox/releases/";
    static final String MANIFEST = GITHUB + "latest/download/update.json";
    static final String OWN_MANIFEST = "https://tvbox.2020109.xyz/update/latest.json";
    static final String MIRROR = "https://gh-proxy.org/";
    static final String SIGNER = "fd5cefd8d31d37adf094fb3c44e04da1ff1483530c32df7c4c2a1218318b50f8";

    static UpdateInfo parse(String value) {
        UpdateInfo info = UpdateInfo.parse(value);
        if (info == null || info.versionName == null
                || !info.versionName.matches("[0-9]{1,6}\\.[0-9]{1,6}\\.[0-9]{1,6}")
                || info.sha256 == null || !info.sha256.matches("[a-fA-F0-9]{64}")) return null;
        String canonical = GITHUB + "download/v" + info.versionName + "/TVBox-"
                + info.versionName + "-arm-release.apk";
        if (!info.apk.contains(canonical)) return null;
        // URLs listed by the release other than the exact canonical APK are not followed.
        info.apk = Arrays.asList(MIRROR + canonical, canonical);
        if (info.changelog != null && info.changelog.length() > 1500)
            info.changelog = info.changelog.substring(0,1500);
        return info;
    }

    static boolean permits(HttpUrl url, boolean mirrors) {
        if (url == null || !url.isHttps() || url.port() != 443 || url.fragment() != null
                || !url.username().isEmpty() || !url.password().isEmpty()) return false;
        String host=url.host(), path=url.encodedPath();
        if ("github.com".equals(host)) return path.startsWith("/etocs/tvbox/releases/");
        if ("release-assets.githubusercontent.com".equals(host)
                || "objects.githubusercontent.com".equals(host)) return true;
        if ("tvbox.2020109.xyz".equals(host)) return !mirrors && "/update/latest.json".equals(path);
        return mirrors && "gh-proxy.org".equals(host)
                && path.startsWith("/https://github.com/etocs/tvbox/releases/download/");
    }

    static boolean sameOfficialSigner(List<String> installed, List<String> downloaded) {
        return installed.size() == 1 && downloaded.size() == 1
                && SIGNER.equals(installed.get(0)) && SIGNER.equals(downloaded.get(0));
    }
    private OfficialRelease() {}
}
