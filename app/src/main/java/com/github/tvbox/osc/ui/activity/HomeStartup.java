package com.github.tvbox.osc.ui.activity;

import com.github.tvbox.osc.bean.SourceBean;

/** Main-thread state for one configuration attempt. JAR completion cannot relaunch a direct home. */
final class HomeStartup {
    private boolean active = true;
    private boolean started;

    boolean isActive() { return active; }
    void cancel() { active = false; }
    void skipHome() { started = true; }

    boolean startOnce(SourceBean source, boolean jarReady, boolean autoLive) {
        if (!active || started || (!jarReady && (autoLive || !isDirect(source)))) return false;
        started = true;
        return true;
    }

    static boolean isDirect(SourceBean source) {
        return source != null && (source.getType() == 0 || source.getType() == 1)
                && !source.getKey().isEmpty() && !source.getApi().isEmpty()
                && !(source.getName().length() <= 3 && source.getName().endsWith("搜"));
    }
}
