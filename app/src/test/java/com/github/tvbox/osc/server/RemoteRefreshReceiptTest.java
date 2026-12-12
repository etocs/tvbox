package com.github.tvbox.osc.server;

import org.junit.Test;

import static org.junit.Assert.*;

public class RemoteRefreshReceiptTest {
    @Test public void receiptCanBeRetriedWithoutRepeatingRefresh() {
        RemoteRefreshReceipt receipt = new RemoteRefreshReceipt();
        assertTrue(receipt.begin("first"));
        assertNull(receipt.result());
        receipt.finish(true);
        assertFalse(receipt.begin("first"));
        assertEquals("accepted", receipt.result());
        assertTrue(receipt.begin("second"));
        assertNull(receipt.result());
        receipt.finish(false);
        assertFalse(receipt.begin("second"));
        assertEquals("rejected", receipt.result());
    }
}
