package com.github.tvbox.osc.update;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class InstallHandoffTest {
    @Test public void permissionReturnRechecksGrantRegardlessOfResultCode() {
        assertEquals(InstallHandoff.Next.CHECK_PACKAGE, InstallHandoff.afterReturn(true, true, 13, 14, true, false));
        assertEquals(InstallHandoff.Next.CHECK_PACKAGE, InstallHandoff.afterReturn(true, true, 13, 14, true, true));
    }

    @Test public void abortedOrFailedInstallerOffersRetryRatherThanRestartingAutomatically() {
        assertEquals(InstallHandoff.Next.RETRY, InstallHandoff.afterReturn(true, true, 13, 14, false, false));
        assertEquals(InstallHandoff.Next.NONE, InstallHandoff.afterReturn(true, true, 13, 14, false, true));
    }

    @Test public void ignoresStaleActivitiesSessionsAndVersions() {
        assertEquals(InstallHandoff.Next.NONE, InstallHandoff.afterReturn(false, true, 13, 14, true, false));
        assertEquals(InstallHandoff.Next.NONE, InstallHandoff.afterReturn(true, false, 13, 14, false, false));
        assertEquals(InstallHandoff.Next.NONE, InstallHandoff.afterReturn(true, true, 14, 14, true, false));
        assertEquals(InstallHandoff.Next.NONE, InstallHandoff.afterReturn(true, true, 15, 14, false, false));
    }
}
