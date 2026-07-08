package com.dmg.hkecom.common.event;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class TestEventPublishingService {

    private final ApplicationEventPublisher publisher;

    TestEventPublishingService(ApplicationEventPublisher publisher) {
        this.publisher = publisher;
    }

    @Transactional
    public void publishAndCommit(OrderPlacedEvent event) {
        publisher.publishEvent(event);
    }

    @Transactional
    public void publishAndRollback(OrderPlacedEvent event) {
        publisher.publishEvent(event);
        throw new RuntimeException("forced rollback for test");
    }
}
