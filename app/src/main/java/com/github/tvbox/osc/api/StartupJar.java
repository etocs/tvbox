package com.github.tvbox.osc.api;

import com.github.tvbox.osc.util.MD5;

import java.io.File;

/** One cache attempt and at most one network retry within the original startup budget. */
final class StartupJar {
    final String url;
    final long deadline;
    private final String digest;
    private final boolean remoteDigest;
    private boolean cacheTried;
    private boolean retried;

    StartupJar(String descriptor, long deadline) {
        String[] parts = descriptor.split(";md5;", 2);
        url = parts[0];
        this.deadline = deadline;
        String value = parts.length > 1 ? parts[1].trim() : "";
        remoteDigest = !value.isEmpty() && !value.matches("(?i)[a-f0-9]{32}");
        digest = remoteDigest ? "" : value;
    }

    boolean tryCache(boolean useCache, boolean fresh, boolean fallback) {
        if (cacheTried || (!fallback && !useCache && (remoteDigest || (!fresh && digest.isEmpty())))) return false;
        cacheTried = true;
        return true;
    }

    boolean retry(long now) {
        if (retried || now >= deadline) return false;
        retried = true;
        return true;
    }

    // For descriptors containing a literal checksum, check both cached and downloaded bytes off the UI thread.
    boolean matches(File file) {
        return file != null && file.isFile() && file.length() > 0
                && (digest.isEmpty() || digest.equalsIgnoreCase(MD5.getFileMd5(file)));
    }
}
