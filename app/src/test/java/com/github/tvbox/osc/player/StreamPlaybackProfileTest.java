package com.github.tvbox.osc.player;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class StreamPlaybackProfileTest {
    @Test public void tenMegabitLinkKeepsSubstantialHeadroom() {
        assertEquals(6_000_000, Math.round(10_000_000 * StreamPlaybackProfile.BANDWIDTH_FRACTION));
        assertEquals(6_000_000, StreamPlaybackProfile.MAX_VIDEO_BITRATE);
        assertEquals(1080, StreamPlaybackProfile.MAX_HEIGHT);
        assertTrue(Math.round(4_000_000 * StreamPlaybackProfile.BANDWIDTH_FRACTION) < 2_500_000);
    }

    @Test public void bufferingLimitsAreOrderedAndBounded() {
        assertTrue(StreamPlaybackProfile.START_BUFFER_MS < StreamPlaybackProfile.RESUME_BUFFER_MS);
        assertTrue(StreamPlaybackProfile.RESUME_BUFFER_MS < StreamPlaybackProfile.MIN_BUFFER_MS);
        assertTrue(StreamPlaybackProfile.MIN_BUFFER_MS < StreamPlaybackProfile.MAX_BUFFER_MS);
        assertTrue(StreamPlaybackProfile.UPGRADE_AFTER_MS < StreamPlaybackProfile.DOWNGRADE_BELOW_MS);
        assertTrue(StreamPlaybackProfile.BUFFER_BYTES <= 24 * 1024 * 1024);
    }
}
