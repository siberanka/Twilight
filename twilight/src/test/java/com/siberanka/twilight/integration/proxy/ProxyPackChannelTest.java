package com.siberanka.twilight.integration.proxy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ProxyPackChannelTest {
    private static final byte[] FIRST = {1, 2, 3};
    private static final byte[] SECOND = {1, 2, 4};

    @Test void aNewerPackIsSentRightAfterTheLastOne() {
        assertTrue(ProxyPackChannel.serves(false, 1_500, FIRST, SECOND));
    }

    @Test void theSamePackWaitsForTheCooldown() {
        assertFalse(ProxyPackChannel.serves(false, 29_999, FIRST, FIRST.clone()));
        assertTrue(ProxyPackChannel.serves(false, 30_000, FIRST, FIRST.clone()));
    }

    @Test void oneTransferAtATime() {
        assertFalse(ProxyPackChannel.serves(true, 60_000, FIRST, SECOND));
        assertTrue(ProxyPackChannel.serves(false, 0, null, FIRST));
    }

    @Test void theNextOfferComesAfterTheProxyDroppedItsRequest() {
        assertTrue(ProxyPackChannel.OFFER_AGAIN_TICKS / 20 > 35);
    }
}
