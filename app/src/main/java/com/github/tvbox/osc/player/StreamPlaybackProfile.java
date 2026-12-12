package com.github.tvbox.osc.player;

/** A conservative EXO playback profile for uncertain links near 10 Mbit/s. */
final class StreamPlaybackProfile {
    static final int MAX_WIDTH = 1920;
    static final int MAX_HEIGHT = 1080;
    static final int MAX_VIDEO_BITRATE = 6_000_000;
    // Leave room for audio, protocol overhead, throughput variation and shared traffic.
    static final float BANDWIDTH_FRACTION = 0.60f;
    static final int UPGRADE_AFTER_MS = 15_000;
    static final int DOWNGRADE_BELOW_MS = 25_000;
    static final int RETAIN_AFTER_DROP_MS = 25_000;
    static final int MIN_BUFFER_MS = 20_000;
    static final int MAX_BUFFER_MS = 40_000;
    static final int START_BUFFER_MS = 2_500;
    static final int RESUME_BUFFER_MS = 6_000;
    static final int BUFFER_BYTES = 24 * 1024 * 1024;

    private StreamPlaybackProfile() { }
}
