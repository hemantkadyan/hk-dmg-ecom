package com.dmg.hkecom.common.event;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Test-only proof that {@link com.dmg.hkecom.common.async.AsyncConfig}'s executor plus
 * {@code @TransactionalEventListener(AFTER_COMMIT)} actually defers execution to a
 * background thread only after the publishing transaction commits. Real consumers
 * (notifications, audit log, fulfillment routing) are added in later commits.
 */
@Component
public class TestOrderPlacedEventListener {

    private final List<OrderPlacedEvent> receivedEvents = Collections.synchronizedList(new ArrayList<>());

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(OrderPlacedEvent event) {
        receivedEvents.add(event);
    }

    public List<OrderPlacedEvent> getReceivedEvents() {
        return List.copyOf(receivedEvents);
    }

    public void reset() {
        receivedEvents.clear();
    }
}
