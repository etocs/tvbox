package com.github.tvbox.osc.server;

/** One receipt per polling session. Network errors may repeat a receipt, never the same action. */
final class RemoteRefreshReceipt {
    private String lastId;
    private String lastResult;

    boolean begin(String id) {
        if (id.equals(lastId)) return false;
        lastId = id;
        lastResult = null;
        return true;
    }

    void finish(boolean accepted) {
        lastResult = accepted ? "accepted" : "rejected";
    }

    String result() {
        return lastResult;
    }
}
