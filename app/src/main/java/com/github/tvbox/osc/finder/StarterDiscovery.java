package com.github.tvbox.osc.finder;

import android.content.Context;
import android.content.SharedPreferences;

import com.github.tvbox.osc.bean.ConfigBean;
import com.github.tvbox.osc.util.ConfigManager;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import okhttp3.Call;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Only the bundled, fixed catalogue is eligible for unattended checks. No imported
 * configs, repository search, cookies, plugins, redirects or home-source changes.
 * The preference record contains timestamps only, not a copy of user subscriptions.
 */
final class StarterDiscovery {
    static final String ENABLED = "enabled"; // Keep established explicit choices.
    static final String REMOTE = "allow_remote_refresh";
    static final long STARTUP_DELAY_MS = 8_000L;
    private static final String ATTEMPT = "starter_attempt";
    private static final String SUCCESS = "starter_success";
    private static final int MAX_PROBES = 2;

    interface Subscription { boolean enabled(); }
    private final Subscription subscription;
    private final SharedPreferences prefs;
    private final ScheduledExecutorService executor;
    private final Runnable notifyState;
    private ScheduledFuture<?> task;
    private long generation;
    private boolean remoteTask;
    private Call inFlight;
    private volatile boolean running;

    static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("source_discovery", Context.MODE_PRIVATE);
    }

    StarterDiscovery(SharedPreferences prefs, ScheduledExecutorService executor,
                     Runnable notifyState, Subscription subscription) {
        this.subscription = subscription;
        this.prefs = prefs;
        this.executor = executor;
        this.notifyState = notifyState;
    }

    static boolean initialize(SharedPreferences prefs, long installed, long updated) {
        if (prefs.contains(ENABLED)) return false;
        boolean fresh = installed > 0 && installed == updated;
        prefs.edit().putBoolean(ENABLED, fresh).apply();
        return fresh;
    }

    static boolean enabled(SharedPreferences prefs) {
        return prefs.getBoolean(ENABLED, false);
    }

    static boolean remoteAllowed(SharedPreferences prefs) {
        return enabled(prefs) && prefs.getBoolean(REMOTE, false);
    }

    static boolean subscribed() {
        ConfigBean entry = ConfigManager.findConfigByUrl(StarterCatalog.CONFIG_URL);
        return entry != null && entry.enabled;
    }

    long lastAttempt() { return prefs.getLong(ATTEMPT, 0); }
    long lastSuccess() { return prefs.getLong(SUCCESS, 0); }
    boolean isRunning() { return running; }

    static long delayMs(long now, long attempt, long success) {
        if (attempt <= 0 || now < attempt) return STARTUP_DELAY_MS;
        long interval = attempt == success ? AutoSourceManager.REFRESH_INTERVAL_MS
                : AutoSourceManager.RETRY_INTERVAL_MS;
        // Never let a stale success force an immediate retry after a newer failure.
        return Math.max(STARTUP_DELAY_MS, interval - (now - attempt));
    }

    synchronized void start() {
        if (task == null && enabled(prefs)) {
            schedule(false, delayMs(System.currentTimeMillis(), lastAttempt(), lastSuccess()));
        }
    }

    synchronized void setEnabled(boolean value) {
        SharedPreferences.Editor edit = prefs.edit().putBoolean(ENABLED, value);
        if (!value) edit.putBoolean(REMOTE, false);
        edit.apply();
        if (value) start();
        else stop();
    }

    synchronized void setRemoteAllowed(boolean value) {
        prefs.edit().putBoolean(REMOTE, value && enabled(prefs)).apply();
        if (!value && remoteTask) {
            stop();
            start();
        }
    }

    synchronized boolean requestRemote() {
        if (!remoteAllowed(prefs) || !subscription.enabled() || remoteTask || running) return false;
        if (task != null) task.cancel(false);
        schedule(true, 0L);
        return true;
    }

    synchronized void stop() {
        generation++;
        if (task != null) task.cancel(false);
        if (inFlight != null) inFlight.cancel();
        task = null;
        remoteTask = false;
    }

    private void schedule(boolean remote, long delay) {
        final long token = ++generation;
        remoteTask = remote;
        task = executor.schedule(() -> check(token), delay, TimeUnit.MILLISECONDS);
    }

    private synchronized boolean allowed(long token) {
        return generation == token && enabled(prefs) && (!remoteTask || remoteAllowed(prefs));
    }

    private void check(long token) {
        long next = AutoSourceManager.REFRESH_INTERVAL_MS;
        boolean started = false;
        try {
            if (!allowed(token) || !subscription.enabled()) return;
            running = started = true;
            notifyState.run();
            boolean ok = probe(StarterCatalog.mediaUrls(), url -> head(token, url));
            synchronized (this) {
                if (!allowed(token) || !subscription.enabled()) return;
                long now = System.currentTimeMillis();
                SharedPreferences.Editor edit = prefs.edit().putLong(ATTEMPT, now);
                if (ok) edit.putLong(SUCCESS, now);
                else next = AutoSourceManager.RETRY_INTERVAL_MS;
                edit.apply();
            }
        } finally {
            synchronized (this) {
                running = false;
                inFlight = null;
                if (generation == token) {
                    task = null;
                    remoteTask = false;
                    if (enabled(prefs)) schedule(false, next);
                }
            }
            if (started) notifyState.run();
        }
    }

    interface Head { boolean available(HttpUrl url) throws IOException; }

    /** Only called with constants from the APK. Never accept an address from the server. */
    static boolean probe(List<String> bundled, Head head) {
        int attempts = 0;
        for (String raw : bundled) {
            if (attempts >= MAX_PROBES || Thread.currentThread().isInterrupted()) break;
            HttpUrl url = raw == null ? null : HttpUrl.parse(raw);
            if (url == null || !url.isHttps() || !"video.blender.org".equals(url.host())
                    || !url.encodedPath().startsWith("/object-storage/web_videos/")
                    || !url.encodedPath().endsWith(".mp4") || !url.username().isEmpty()
                    || !url.password().isEmpty() || url.port() != 443
                    || url.query() != null || url.fragment() != null) continue;
            attempts++;
            try {
                if (head.available(url)) return true;
            } catch (IOException ignored) {
                // Try one other title; no network/error text is retained.
            }
        }
        return false;
    }

    private boolean head(long token, HttpUrl url) throws IOException {
        Call call = Network.CLIENT.newCall(new Request.Builder().url(url).head().build());
        synchronized (this) {
            if (!allowed(token) || !subscription.enabled()) return false;
            inFlight = call;
        }
        try (Response response = call.execute()) {
            String type = response.header("Content-Type", "");
            return response.isSuccessful() && type.regionMatches(true, 0, "video/", 0, 6);
        }
    }

    private static final class Network {
        static final OkHttpClient CLIENT = new OkHttpClient.Builder()
                .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
                .callTimeout(5, TimeUnit.SECONDS).build();
    }
}
