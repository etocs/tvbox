package com.github.tvbox.osc.viewmodel;

/** Serialize completion and make switches, cancellation and late replies safe. */
final class HomeLoadGate {
    private int active;
    private boolean applied;
    private boolean usable;
    private HomeDiagnostics.Attempt attempt;
    synchronized int begin() {
        attempt = null;
        applied = false;
        usable = false;
        return ++active;
    }
    synchronized void observe(int request, String name, boolean cached) {
        if (request == active && !applied)
            attempt = new HomeDiagnostics.Attempt(name, cached, System.nanoTime());
    }
    boolean complete(int request, boolean available) {
        return complete(request, available, HomeDiagnostics.Problem.NO_DATA);
    }
    synchronized boolean complete(int request, boolean available, HomeDiagnostics.Problem failure) {
        if (request != active || applied) return false;
        applied = true;
        usable = available;
        if (attempt != null) {
            attempt.finish(available, failure, System.nanoTime());
            attempt = null;
        }
        return true;
    }
    synchronized boolean current(int request) {
        return request == active;
    }
    synchronized boolean canEnrich(int request) {
        return request == active && applied && usable;
    }
}
