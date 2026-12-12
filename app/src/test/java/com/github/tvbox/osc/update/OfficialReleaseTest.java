package com.github.tvbox.osc.update;

import org.junit.Test;
import okhttp3.HttpUrl;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.*;

public class OfficialReleaseTest {
    private static final String GOOD=OfficialRelease.GITHUB+"download/v1.4.2/TVBox-1.4.2-arm-release.apk";
    private static final String DIGEST="aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private String info(String url,String digest) {
        return "{\"versionCode\":9,\"versionName\":\"1.4.2\",\"sha256\":\""+digest+
                "\",\"apk\":[\"https://unrelated.example/fake.apk\",\""+url+"\"]}";
    }

    @Test public void officialManifestRebuildsMirrorOrder() {
        UpdateInfo parsed=OfficialRelease.parse(info(GOOD,DIGEST));
        assertNotNull(parsed);
        assertEquals(Arrays.asList(OfficialRelease.MIRROR+GOOD,GOOD),parsed.apk);
        assertTrue(parsed.isNewerThan(8)); assertFalse(parsed.isNewerThan(9));
    }
    @Test public void invalidSourceOrDigestFailsClosed() {
        assertNull(OfficialRelease.parse(info(GOOD,"123")));
        assertNull(OfficialRelease.parse(info(GOOD.replace("etocs/tvbox","other/tvbox"),DIGEST)));
        assertNull(OfficialRelease.parse(info(GOOD.replace("v1.4.2","v1.4.3"),DIGEST)));
        assertNull(OfficialRelease.parse(info(GOOD+"?alternate=1",DIGEST)));
    }
    @Test public void redirectPolicySeparatesMirrorsFromManifest() {
        assertTrue(OfficialRelease.permits(HttpUrl.parse(OfficialRelease.MIRROR+GOOD),true));
        assertFalse(OfficialRelease.permits(HttpUrl.parse(OfficialRelease.MIRROR+GOOD),false));
        assertTrue(OfficialRelease.permits(HttpUrl.parse(OfficialRelease.OWN_MANIFEST),false));
        assertTrue(OfficialRelease.permits(HttpUrl.parse("https://release-assets.githubusercontent.com/path"),true));
        assertFalse(OfficialRelease.permits(HttpUrl.parse("https://gh-proxy.org/https://other.example"),true));
        assertFalse(OfficialRelease.permits(HttpUrl.parse("https://localhost/file"),true));
        assertFalse(OfficialRelease.permits(HttpUrl.parse(GOOD.replace("https:","http:")),true));
        assertFalse(OfficialRelease.permits(HttpUrl.parse(GOOD.replace("github.com","github.com.evil.example")),true));
    }
    @Test public void apkAndCurrentInstallationMustBothUsePinnedSigner() {
        assertTrue(OfficialRelease.sameOfficialSigner(Collections.singletonList(OfficialRelease.SIGNER),
                Collections.singletonList(OfficialRelease.SIGNER)));
        assertFalse(OfficialRelease.sameOfficialSigner(Collections.singletonList(DIGEST),
                Collections.singletonList(OfficialRelease.SIGNER)));
        assertFalse(OfficialRelease.sameOfficialSigner(Collections.singletonList(OfficialRelease.SIGNER),
                Arrays.asList(OfficialRelease.SIGNER,DIGEST)));
    }
}
