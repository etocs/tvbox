package com.github.tvbox.osc.viewmodel;

import java.io.InterruptedIOException;
import java.net.SocketTimeoutException;
import java.util.ArrayDeque;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

/** Passive, process-local history. Never retain a source object, key, URL or exception. */
public final class HomeDiagnostics {
    private static final int LIMIT = 8;
    private static final ArrayDeque<String> recent = new ArrayDeque<>(LIMIT);
    private static final Pattern DECORATION = Pattern.compile("[\\p{So}\\uFE0F]");
    private static final Pattern LABEL = Pattern.compile("[一-鿿a-zA-Z0-9 _·()（）【】｜|-]{1,16}");

    enum Problem {
        NO_DATA("失败：无内容"), REQUEST("失败：请求异常"), TIMEOUT("超时"), BUSY("失败：任务繁忙");
        final String text;
        Problem(String text) { this.text = text; }
    }

    // The HTTP call budget can fire before the whole-home deadline.
    static Problem classify(Throwable error) {
        for (int depth = 0; error != null && depth < 8; depth++, error = error.getCause()) {
            if (error instanceof SocketTimeoutException || error instanceof TimeoutException
                    || (error instanceof InterruptedIOException && "timeout".equalsIgnoreCase(error.getMessage()))) {
                return Problem.TIMEOUT;
            }
        }
        return Problem.REQUEST;
    }

    private static String safeName(String name) {
        if (name == null || name.length() > 64) return "匿名片源";
        String text = DECORATION.matcher(name).replaceAll("").trim();
        return LABEL.matcher(text).matches() ? text : "匿名片源";
    }

    /** Kept by the gate only until the first accepted result or a switch/cancel. */
    static final class Attempt {
        private final String name;
        private final boolean cached;
        private final long started;

        Attempt(String name, boolean cached, long started) {
            this.name = safeName(name);
            this.cached = cached;
            this.started = started;
        }

        void finish(boolean available, Problem failure, long ended) {
            long millis = TimeUnit.NANOSECONDS.toMillis(Math.max(0L, ended - started));
            String status = available ? (cached ? "缓存命中" : "成功") : failure.text;
            record(name + "  ·  " + status + "  ·  " + millis + " ms");
        }
    }

    private static synchronized void record(String line) {
        if (recent.size() == LIMIT) recent.removeLast();
        recent.addFirst(line);
    }

    public static synchronized String describe() {
        if (recent.isEmpty()) return "暂无记录。打开首页或切换片源后，可在这里查看加载结果。";
        StringBuilder text = new StringBuilder("首页栏目加载，最新在前。仅保留本次运行的最近 " + LIMIT + " 条。\n");
        for (String line : recent) text.append('\n').append(line);
        return text.append("\n\n缓存命中不代表网络速度。连续超时或失败时，可切换首页站源。").toString();
    }

    public static synchronized void clear() {
        recent.clear();
    }

    private HomeDiagnostics() {}
}
