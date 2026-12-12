package com.github.tvbox.osc.server;

import java.io.IOException;

/** Server confirmation and local consent are different: a restored token always starts unverified. */
final class ManagedPairing {
    volatile boolean paired;
    volatile boolean remembered;
    boolean saving; // main thread only

    ManagedPairing(boolean restored) {
        remembered = restored;
    }

    boolean canRemember(int sdk) {
        return sdk >= 23 && paired && !remembered && !saving;
    }

    boolean keepOnExit() {
        return remembered || saving;
    }

    /** False means the server explicitly invalidated an established pairing. */
    boolean verify(Object value) throws IOException {
        if (!(value instanceof Boolean)) throw new IOException("Invalid pairing status");
        boolean established = remembered || paired;
        paired = Boolean.TRUE.equals(value);
        return paired || !established;
    }
}
