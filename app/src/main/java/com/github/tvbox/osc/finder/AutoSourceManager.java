package com.github.tvbox.osc.finder;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;

import com.github.tvbox.osc.bean.ConfigBean;
import com.github.tvbox.osc.util.ConfigManager;
import com.github.tvbox.osc.util.LOG;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;

/** 自动检查内置目录；站外扩展搜索与合并只由本机用户发起。 */
public final class AutoSourceManager {
    public static final long REFRESH_INTERVAL_MS = 60L * 60L * 1000L;
    public static final long RETRY_INTERVAL_MS = 15L * 60L * 1000L;
    private static volatile AutoSourceManager sInstance;

    /** 首次安装才使用新默认值；旧版本未配置、已显式开关或恢复的用户不被重置。 */
    public static boolean initializeFirstInstall(Context context) {
        SharedPreferences prefs = StarterDiscovery.preferences(context);
        if (prefs.contains(StarterDiscovery.ENABLED)) return false;
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return StarterDiscovery.initialize(prefs, info.firstInstallTime, info.lastUpdateTime);
        } catch (PackageManager.NameNotFoundException | SecurityException unavailable) {
            return false;
        }
    }

    public static boolean isDiscoveryEnabled(Context context) {
        return StarterDiscovery.enabled(StarterDiscovery.preferences(context));
    }

    public static void setDiscoveryEnabled(Context context, boolean enabled) {
        get(context).starter.setEnabled(enabled);
    }

    public static boolean isRemoteRefreshAllowed(Context context) {
        return StarterDiscovery.remoteAllowed(StarterDiscovery.preferences(context));
    }

    public static void setRemoteRefreshAllowed(Context context, boolean allowed) {
        get(context).starter.setRemoteAllowed(allowed);
    }

    public static boolean hasStarterSubscription() {
        return StarterDiscovery.subscribed();
    }

    public boolean canRefreshRemotely() {
        return isRemoteRefreshAllowed(appContext) && StarterDiscovery.subscribed();
    }

    public synchronized boolean requestRemoteRefresh() {
        return !manualPending && !refreshing && starter.requestRemote();
    }

    /** 对外状态快照（不可变）。 */
    public static final class State {
        private final boolean refreshing;
        private final String stage;
        private final int usableCount;
        private final long lastCheckedAt;
        private final long lastAttemptAt;
        private final boolean lastAttemptOk;
        private final boolean attempted;
        private final int failStreak;
        private final String lastError;

        State(boolean refreshing, String stage, int usableCount, long lastCheckedAt,
              long lastAttemptAt, boolean lastAttemptOk, boolean attempted,
              int failStreak, String lastError) {
            this.refreshing = refreshing;
            this.stage = stage;
            this.usableCount = usableCount;
            this.lastCheckedAt = lastCheckedAt;
            this.lastAttemptAt = lastAttemptAt;
            this.lastAttemptOk = lastAttemptOk;
            this.attempted = attempted;
            this.failStreak = failStreak;
            this.lastError = lastError;
        }

        public boolean isRefreshing() {
            return refreshing;
        }

        /** 当前阶段描述（搜索中 / 验证 3/12…），未在刷新时为 null。 */
        public String getStage() {
            return stage;
        }

        public int getUsableCount() {
            return usableCount;
        }

        /** 上次「发现 + 验证」完成的时间。 */
        public long getLastCheckedAt() {
            return lastCheckedAt;
        }

        public long getLastAttemptAt() {
            return lastAttemptAt;
        }

        public boolean isLastAttemptOk() {
            return lastAttemptOk;
        }

        public boolean hasAttempted() {
            return attempted;
        }

        public int getFailStreak() {
            return failStreak;
        }

        public String getLastError() {
            return lastError;
        }

        /** 一句话状态，可直接丢给 UI。 */
        public String describe() {
            if (refreshing || stage != null) {
                return stage == null ? "正在自动找源…" : stage;
            }
            if (usableCount <= 0) {
                if (!attempted) {
                    return "暂无验证结果。可选择「手动扩展找源」";
                }
                return "暂时没有可用源" + (lastError == null ? "" : "：" + lastError);
            }
            StringBuilder sb = new StringBuilder("本地已保存 ").append(usableCount).append(" 个可用源");
            if (lastCheckedAt > 0) {
                sb.append("，上次验证 ").append(ago(lastCheckedAt));
            }
            if (attempted && !lastAttemptOk) {
                sb.append("；上次检查失败，保留原结果")
                        .append(lastError == null ? "" : "（" + lastError + "）");
            }
            return sb.toString();
        }

        private static String ago(long at) {
            long ms = System.currentTimeMillis() - at;
            if (ms < 60_000L) {
                return "刚刚";
            }
            if (ms < 3600_000L) {
                return (ms / 60_000L) + " 分钟前";
            }
            if (ms < 24L * 3600_000L) {
                return (ms / 3600_000L) + " 小时前";
            }
            return (ms / (24L * 3600_000L)) + " 天前";
        }
    }

    /** 状态变化回调（主线程）。 */
    public interface Listener {
        void onState(State state);
    }

    private final Context appContext;
    private final SourceCache cache;
    private final StarterDiscovery starter;
    private volatile SourceFinder finder;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(
            new ThreadFactory() {
                @Override public Thread newThread(Runnable job) {
                    Thread t = new Thread(job, "auto-source");
                    t.setDaemon(true);
                    return t;
                }
            });
    private volatile boolean refreshing;
    private boolean manualPending;
    private volatile String stage;
    private volatile SourceFinder.Report lastReport;

    private AutoSourceManager(Context context) {
        this.appContext = context.getApplicationContext();
        this.cache = new SourceCache(appContext);
        this.starter = new StarterDiscovery(StarterDiscovery.preferences(appContext),
                scheduler, this::notifyState, StarterDiscovery::subscribed);
    }

    private synchronized SourceFinder finder() {
        if (finder == null) finder = new SourceFinder(appContext);
        return finder;
    }

    public static AutoSourceManager get(Context context) {
        if (sInstance == null) {
            synchronized (AutoSourceManager.class) {
                if (sInstance == null) {
                    sInstance = new AutoSourceManager(context);
                }
            }
        }
        return sInstance;
    }

    /** 多次打开找源页只保留一个定时任务，不读写用户配置、不阻塞首页。 */
    public void start() { starter.start(); }
    public void stop() { starter.stop(); }

    // ---------------- 读取 ----------------

    /** 本地缓存的可用源（已排序，best 打头）；零网络。 */
    public List<Finding> usableCached() {
        List<Finding> cached = cache.usable();
        if (cached.isEmpty() && lastReport != null) {
            return lastReport.usable();
        }
        return cached;
    }

    /** 默认订阅的探测结果与手动扩展的源分开保存，不参与手动配置的合并。 */
    public List<Finding> allCached() {
        List<Finding> results = new ArrayList<>(cache.load());
        long success = starter.lastSuccess();
        if (success > 0 && StarterDiscovery.subscribed()) {
            Finding local = Finding.of(StarterCatalog.NAME, StarterCatalog.CONFIG_URL, Finding.ORIGIN_LOCAL, null);
            local.setUsable(true);
            local.setCheckedAt(success);
            local.setSiteCount(1);
            local.setVerifiedSites(1);
            results.add(0, local);
        }
        return results;
    }

    /** 最近一次完整的发现结果；还没跑过时为 null。 */
    public SourceFinder.Report lastReport() {
        return lastReport;
    }

    public SourceCache cache() {
        return cache;
    }

    public SourceIndex index() {
        return finder().index();
    }

    public State state() {
        int count = 0;
        for (Finding f : allCached()) if (f.isUsable()) count++;
        boolean checking = starter.isRunning();
        boolean latest = starter.lastAttempt() > cache.lastAttemptAt() && StarterDiscovery.subscribed();
        boolean ok = latest ? starter.lastSuccess() == starter.lastAttempt() : cache.lastAttemptOk();
        return new State(refreshing || checking, checking ? "正在检查默认订阅…" : stage, count,
                latest ? starter.lastSuccess() : cache.savedAt(),
                latest ? starter.lastAttempt() : cache.lastAttemptAt(), ok, latest || cache.hasAttempted(),
                latest ? (ok ? 0 : 1) : cache.failStreak(),
                latest ? (ok ? null : "默认订阅暂时无法连接") : cache.lastError());
    }

    /** 本机手动扩展找源是一次性操作，绝不将其排成后台定时扫描。 */
    public synchronized void refreshAsync(boolean includeGithub) {
        if (manualPending || refreshing) return;
        manualPending = true;
        scheduler.execute(() -> {
            try {
                refreshSync(includeGithub);
                if (cache.lastAttemptOk()) autoMergeToLocal();
            } catch (Throwable failure) {
                cache.markAttempt(false, failure.getClass().getSimpleName());
                notifyState();
            } finally {
                synchronized (this) { manualPending = false; }
            }
        });
    }

    /** 同步刷新（阻塞，自己找后台线程调用）。 */
    public SourceFinder.Report refreshSync(boolean includeGithub) {
        finder().reloadIndex();
        cache.setIncludeGithub(includeGithub);
        return doRefresh(includeGithub);
    }

    /**
     * 手动验证一个地址，通过就写入本地缓存（不影响当前配置）。
     *
     * <p>对应界面上的「验证并保存」：用户从别处拿到一个配置地址，
     * 不想等后台定时任务，也不想先启用它，只想确认它能不能用并留档。
     * 验证跑在调度线程上，回调切回主线程。
     */
    public void verifyAndSaveAsync(final String url, final String name,
                                   final VerifyCallback callback) {
        scheduler.execute(new Runnable() {
            @Override
            public void run() {
                final Finding finding = finder().verify(url, name, Finding.ORIGIN_MANUAL);
                if (finding.isUsable()) {
                    cache.upsert(finding);
                    syncConfigs(cache.load());
                }
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (callback != null) {
                            callback.onDone(finding, finding.isUsable());
                        }
                    }
                });
                notifyState();
            }
        });
    }

    /** 手动验证的回调（主线程）。 */
    public interface VerifyCallback {
        void onDone(Finding finding, boolean saved);
    }

    /** 从本地缓存删除一条（不处理当前正在使用的配置）。 */
    public void removeCached(String url) {
        cache.remove(url);
        syncConfigs(cache.load());
        notifyState();
    }

    // ---------------- 本地合并源 ----------------

    /** 合并完成回调（主线程）。 */
    public interface MergeCallback {
        void onDone(boolean ok, String message, ConfigBean config, int spiderSiteCount);
    }

    /** 本地合并源文件是否已生成。 */
    public boolean hasMergedSource() {
        return LocalSourceStore.mergedFile(appContext).isFile();
    }

    /**
     * 把所有可用源里的视频源合并成一个本地源，并写入配置列表（不切换当前配置）。
     * 跑在调度线程上，和自动找源串行，不会读到写了一半的缓存。
     */
    public void mergeToLocalAsync(final MergeCallback callback) {
        scheduler.execute(new Runnable() {
            @Override
            public void run() {
                final LocalSourceBuilder.Outcome outcome = buildMerged();
                final ConfigBean bean = outcome.ok ? ensureMergedConfig() : null;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (callback != null) {
                            callback.onDone(outcome.ok, outcome.message, bean,
                                    outcome.result == null ? 0 : outcome.result.spiderSiteCount);
                        }
                    }
                });
            }
        });
    }

    private LocalSourceBuilder.Outcome buildMerged() {
        stage = "正在合并视频源…";
        notifyState();
        try {
            return new LocalSourceBuilder(appContext).build(cache.usable(),
                    new LocalSourceBuilder.Progress() {
                        @Override
                        public void onStep(String message) {
                            stage = message;
                            notifyState();
                        }
                    });
        } catch (Throwable t) {
            LOG.e("合并视频源异常", t);
            return new LocalSourceBuilder.Outcome(false,
                    "合并失败：" + t.getClass().getSimpleName(), null);
        } finally {
            stage = null;
            notifyState();
        }
    }

    /** 配置列表里没有合并源就在最前面加一条；有就保持用户的启停状态不变，并确保它排在第一位。 */
    private ConfigBean ensureMergedConfig() {
        ConfigBean bean = ConfigManager.findConfigByUrl(LocalSourceStore.MERGED_URL);
        List<ConfigBean> configs = ConfigManager.getConfigs();
        if (bean == null) {
            bean = new ConfigBean(LocalSourceStore.MERGED_NAME, LocalSourceStore.MERGED_URL);
            configs.add(0, bean);
            ConfigManager.saveConfigs(configs);
            return bean;
        }
        for (int i = 0; i < configs.size(); i++) {
            ConfigBean exist = configs.get(i);
            if (exist != null && bean.id.equals(exist.id)) {
                if (i > 0) {
                    configs.remove(i);
                    configs.add(0, exist);
                    ConfigManager.saveConfigs(configs);
                }
                break;
            }
        }
        return bean;
    }

    /**
     * 自动合并：只要缓存里有可用源，就把它们合并成本地合并源并写入配置列表。
     *
     * <p>首次也会自动生成（不要求用户先点过「合并到本地」）；已有合并源时顺带重建，
     * 让它跟上最新的可用源。不切换当前配置、不发首页刷新事件：用户可能正在播放，
     * 新内容在下次加载配置时生效。只能在调度线程上调用（和找源、手动合并串行）。
     */
    private void autoMergeToLocal() {
        if (cache.usable().isEmpty()) {
            return;
        }
        boolean existed = hasMergedSource();
        LocalSourceBuilder.Outcome outcome = buildMerged();
        if (!outcome.ok) {
            LOG.w((existed ? "自动重建合并源失败，保留旧文件：" : "自动合并失败：") + outcome.message);
            return;
        }
        ensureMergedConfig();
        LOG.i("自动合并完成：" + outcome.message);
    }

    public void addListener(Listener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    // ---------------- 内部：执行 ----------------

    private SourceFinder.Report doRefresh(boolean includeGithub) {
        synchronized (this) {
            if (refreshing) {
                return lastReport;
            }
            refreshing = true;
        }
        notifyState();
        try {
            SourceFinder.Report report = finder().discover(includeGithub, new SourceFinder.Listener() {
                @Override
                public void onStage(String message) {
                    stage = message;
                    notifyState();
                }

                @Override
                public void onFound(Finding finding, int done, int total) {
                    stage = "已验证 " + done + "/" + total + "：" + finding.getName()
                            + (finding.isUsable() ? " ✓" : " ✗");
                    if (finding.isUsable()) {
                        cache.upsert(finding);
                        syncConfigs(cache.load());
                    }
                    notifyState();
                }
            });
            lastReport = report;
            persist(report);
            return report;
        } finally {
            refreshing = false;
            stage = null;
            notifyState();
        }
    }

    /**
     * 落地验证结果。
     *
     * <p>只有「这次真的验证出可用源」才覆盖旧缓存；一个都没验出来时保留旧的，
     * 并把失败原因记下来交给重试策略。
     */
    private void persist(SourceFinder.Report report) {
        List<Finding> usable = report.usable();
        if (!usable.isEmpty()) {
            cache.save(report.all());
            syncConfigs(report.all());
            cache.markAttempt(true, null);
            LOG.i("源缓存已更新：" + usable.size() + " 个可用源");
            return;
        }
        String why = report.note() == null ? "本次验证没有可用的源" : report.note();
        if (report.all().isEmpty()) {
            why = "没有可验证的候选源";
        }
        cache.markAttempt(false, why);
        LOG.w("本次没有验证出可用源，保留旧缓存：" + why);
    }

    /** Discovered raw configurations are visible in Finder, but not loaded as a home source. */
    private void syncConfigs(List<Finding> findings) {
        if (findings == null || findings.isEmpty()) return;
        List<ConfigBean> configs = ConfigManager.getConfigs();
        boolean changed = false;
        for (Finding finding : findings) {
            if (finding == null || !finding.isUsable() || finding.getUrl() == null) continue;
            String url = finding.getUrl().trim();
            if (url.isEmpty() || findConfig(configs, url) != null) continue;
            ConfigBean candidate = new ConfigBean(finding.getName(), url);
            candidate.autoSource = true;
            candidate.enabled = false;
            configs.add(candidate);
            changed = true;
        }
        if (changed) ConfigManager.saveConfigs(configs);
    }

    static ConfigBean selectConfigToApply(List<ConfigBean> configs,
                                         List<ConfigBean> orderedUsable,
                                         String homeConfigId) {
        if (homeConfigId != null && !homeConfigId.isEmpty() && configs != null) {
            for (ConfigBean bean : configs) {
                if (bean != null && homeConfigId.equals(bean.id) && bean.enabled
                        && bean.apiUrl != null && !bean.apiUrl.trim().isEmpty()) {
                    return bean;
                }
            }
        }
        if (orderedUsable != null) {
            for (ConfigBean bean : orderedUsable) {
                if (bean != null && bean.enabled
                        && bean.apiUrl != null && !bean.apiUrl.trim().isEmpty()) {
                    return bean;
                }
            }
        }
        return null;
    }

    private static ConfigBean findConfig(List<ConfigBean> configs, String url) {
        for (ConfigBean bean : configs) {
            if (bean != null && bean.apiUrl != null && url.equals(bean.apiUrl.trim())) {
                return bean;
            }
        }
        return null;
    }

    private void notifyState() {
        if (listeners.isEmpty()) return;
        final State snapshot = state();
        main.post(new Runnable() {
            @Override
            public void run() {
                for (Listener l : listeners) {
                    try {
                        l.onState(snapshot);
                    } catch (Exception e) {
                        LOG.w("找源监听器异常：" + e);
                    }
                }
            }
        });
    }

    public static String describePolicy(Context context) {
        return (isDiscoveryEnabled(context)
                ? "后台每小时检查默认订阅，失败 15 分钟后重试。" : "后台找源已关闭。")
                + "手动扩展才搜索站外索引并合并纯数据源。";
    }
}
