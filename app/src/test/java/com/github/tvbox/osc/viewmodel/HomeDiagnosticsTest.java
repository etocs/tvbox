package com.github.tvbox.osc.viewmodel;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.SocketTimeoutException;
import java.util.concurrent.TimeoutException;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.*;

public class HomeDiagnosticsTest {
    @Before @After public void reset() {
        HomeDiagnostics.clear();
    }

    @Test public void newestFirstDistinguishesCacheFromNetworkAndReportsMilliseconds() {
        new HomeDiagnostics.Attempt("🎥蓝天", false, 2000000L)
                .finish(true, HomeDiagnostics.Problem.NO_DATA, 254900000L);
        new HomeDiagnostics.Attempt("本站", true, 5000000L)
                .finish(true, HomeDiagnostics.Problem.NO_DATA, 5100000L);
        String report = HomeDiagnostics.describe();
        assertTrue(report.contains("蓝天  ·  成功  ·  252 ms"));
        assertTrue(report.contains("本站  ·  缓存命中  ·  0 ms"));
        assertTrue(report.indexOf("本站") < report.indexOf("蓝天"));
    }

    @Test public void switchedCancelledLateOrUnconfiguredRequestsDoNotPolluteHistory() {
        HomeLoadGate gate = new HomeLoadGate();
        int abandoned = gate.begin();
        gate.observe(abandoned, "旧站", false);
        int current = gate.begin();
        gate.observe(current, "新站", false);
        assertFalse(gate.complete(abandoned, true));
        assertTrue(gate.complete(current, false, HomeDiagnostics.Problem.TIMEOUT));
        assertFalse(gate.complete(current, true));
        int unconfigured = gate.begin();
        assertTrue(gate.complete(unconfigured, false));
        String report = HomeDiagnostics.describe();
        assertFalse(report.contains("旧站"));
        assertTrue(report.contains("新站  ·  超时"));
        assertFalse(report.contains("成功"));
        assertFalse(report.contains("无内容"));
        assertEquals(report.indexOf("新站"), report.lastIndexOf("新站"));
    }

    @Test public void exceptionTypesAndMissingContentAreDifferent() {
        assertEquals(HomeDiagnostics.Problem.TIMEOUT, HomeDiagnostics.classify(new SocketTimeoutException()));
        assertEquals(HomeDiagnostics.Problem.TIMEOUT, HomeDiagnostics.classify(new InterruptedIOException("timeout")));
        assertEquals(HomeDiagnostics.Problem.TIMEOUT, HomeDiagnostics.classify(new IOException(new TimeoutException())));
        assertEquals(HomeDiagnostics.Problem.REQUEST, HomeDiagnostics.classify(new IOException("timeout")));
        HomeLoadGate gate = new HomeLoadGate();
        int empty = gate.begin();
        gate.observe(empty, "空站", false);
        assertTrue(gate.complete(empty, false));
        int rejected = gate.begin();
        gate.observe(rejected, "繁忙站", false);
        assertTrue(gate.complete(rejected, false, HomeDiagnostics.Problem.BUSY));
        String report = HomeDiagnostics.describe();
        assertTrue(report.contains("空站  ·  失败：无内容"));
        assertTrue(report.contains("繁忙站  ·  失败：任务繁忙"));
    }

    @Test public void unsafeNamesAndExceptionsNeverAppear() {
        HomeLoadGate gate = new HomeLoadGate();
        for (String name : new String[] {null, "https://test:secret@host", "a?token=secret", "test/secret", "test\nsecret", "a%2Fsecret", "secret.com"}) {
            int request = gate.begin();
            gate.observe(request, name, false);
            assertTrue(gate.complete(request, false, HomeDiagnostics.classify(new IOException("sensitive details"))));
        }
        String report = HomeDiagnostics.describe();
        assertTrue(report.contains("匿名片源  ·  失败：请求异常"));
        assertFalse(report.contains("secret"));
        assertFalse(report.contains("sensitive"));
    }

    @Test public void historyIsBoundedAndCanBeCleared() {
        HomeLoadGate gate = new HomeLoadGate();
        for (int i = 0; i < 10; i++) {
            int request = gate.begin();
            gate.observe(request, "站点" + i, false);
            assertTrue(gate.complete(request, true));
        }
        String report = HomeDiagnostics.describe();
        assertFalse(report.contains("站点1"));
        assertTrue(report.contains("站点2"));
        assertTrue(report.contains("站点9"));
        HomeDiagnostics.clear();
        assertTrue(HomeDiagnostics.describe().startsWith("暂无记录"));
    }
}
