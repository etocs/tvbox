package com.github.tvbox.osc.viewmodel;

/** Serialize completion and make switches, cancellation and late replies safe. */
final class HomeLoadGate {
    private int active;
    private boolean applied;
    private boolean usable;
    synchronized int begin() {
        applied = false;
        usable = false;
        return ++active;
    }
    synchronized boolean complete(int request, boolean available) {
        if (request != active || applied) return false;
        applied = true;
        usable = available;
        return true;
    }
    synchronized boolean current(int request) {
        return request == active;
    }
    synchronized boolean canEnrich(int request) {
        return request == active && applied && usable;
    }
}
