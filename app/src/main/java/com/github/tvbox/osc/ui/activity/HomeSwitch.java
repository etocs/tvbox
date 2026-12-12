package com.github.tvbox.osc.ui.activity;

import com.github.tvbox.osc.bean.SourceBean;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Keep the displayed source active until a candidate actually returns usable data. */
final class HomeSwitch {
    private static final int MAX_ATTEMPTS = 3;
    private final List<SourceBean> candidates;
    private int index;

    private HomeSwitch(List<SourceBean> candidates) {
        this.candidates = candidates;
    }

    static HomeSwitch manual(SourceBean source) {
        return new HomeSwitch(Collections.singletonList(source));
    }

    static HomeSwitch random(List<SourceBean> dedupedSites, SourceBean current) {
        List<SourceBean> candidates = new ArrayList<>();
        for (SourceBean site : dedupedSites) {
            if (HomeStartup.isDirect(site) && (current == null || !site.getKey().equals(current.getKey())))
                candidates.add(site);
        }
        Collections.shuffle(candidates);
        return candidates.isEmpty() ? null : new HomeSwitch(candidates);
    }

    SourceBean candidate() {
        return candidates.get(index);
    }

    boolean retry() {
        if (index + 1 >= MAX_ATTEMPTS || index + 1 >= candidates.size()) return false;
        index++;
        return true;
    }

    SourceBean confirmed(String returnedKey, boolean usable) {
        return usable && candidate().getKey().equals(returnedKey) ? candidate() : null;
    }
}
