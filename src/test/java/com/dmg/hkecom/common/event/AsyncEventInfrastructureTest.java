package com.dmg.hkecom.common.event;

import com.dmg.hkecom.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AsyncEventInfrastructureTest extends IntegrationTestBase {

    @Autowired
    private TestEventPublishingService publishingService;
    @Autowired
    private TestOrderPlacedEventListener listener;

    @BeforeEach
    void resetListener() {
        listener.reset();
    }

    @Test
    void listenerFiresAfterCommit() throws Exception {
        OrderPlacedEvent event = new OrderPlacedEvent(1L, 2L, "customer@example.com", new BigDecimal("100.00"));

        publishingService.publishAndCommit(event);

        awaitEvents(1);
        assertThat(listener.getReceivedEvents()).containsExactly(event);
    }

    @Test
    void listenerDoesNotFireAfterRollback() throws Exception {
        OrderPlacedEvent event = new OrderPlacedEvent(1L, 2L, "customer@example.com", new BigDecimal("100.00"));

        assertThatThrownBy(() -> publishingService.publishAndRollback(event))
                .isInstanceOf(RuntimeException.class);

        Thread.sleep(300);
        assertThat(listener.getReceivedEvents()).isEmpty();
    }

    private void awaitEvents(int expectedCount) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 2000;
        while (System.currentTimeMillis() < deadline) {
            if (listener.getReceivedEvents().size() >= expectedCount) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Timed out waiting for async event listener");
    }
}
