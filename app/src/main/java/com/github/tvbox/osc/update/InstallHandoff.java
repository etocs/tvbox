package com.github.tvbox.osc.update;

/** Install-result routing, kept free of Android UI so the return paths can be regression-tested. */
final class InstallHandoff {
    enum Next { NONE, CHECK_PACKAGE, RETRY }

    static Next afterReturn(boolean currentSession, boolean activityAlive, int installedVersion,
                            int pendingVersion, boolean fromPermissions, boolean installedResult) {
        if (!currentSession || !activityAlive || installedVersion >= pendingVersion) return Next.NONE;
        // Permission settings may return RESULT_CANCELED even after a successful grant.
        if (fromPermissions) return Next.CHECK_PACKAGE;
        return installedResult ? Next.NONE : Next.RETRY;
    }

    private InstallHandoff() { }
}
