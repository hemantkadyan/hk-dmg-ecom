package com.dmg.hkecom.returns;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;

import static org.assertj.core.api.Assertions.assertThat;

class ReturnStatusTest {

    @Test
    void requestedCanTransitionToApprovedOrRejected() {
        assertThat(ReturnStatus.REQUESTED.canTransitionTo(ReturnStatus.APPROVED)).isTrue();
        assertThat(ReturnStatus.REQUESTED.canTransitionTo(ReturnStatus.REJECTED)).isTrue();
        for (ReturnStatus other : EnumSet.of(ReturnStatus.REQUESTED, ReturnStatus.RECEIVED, ReturnStatus.REFUNDED)) {
            assertThat(ReturnStatus.REQUESTED.canTransitionTo(other)).isFalse();
        }
    }

    @Test
    void approvedCanOnlyTransitionToReceived() {
        assertThat(ReturnStatus.APPROVED.canTransitionTo(ReturnStatus.RECEIVED)).isTrue();
        for (ReturnStatus other : EnumSet.of(ReturnStatus.REQUESTED, ReturnStatus.APPROVED, ReturnStatus.REJECTED, ReturnStatus.REFUNDED)) {
            assertThat(ReturnStatus.APPROVED.canTransitionTo(other)).isFalse();
        }
    }

    @Test
    void receivedCanOnlyTransitionToRefunded() {
        assertThat(ReturnStatus.RECEIVED.canTransitionTo(ReturnStatus.REFUNDED)).isTrue();
        for (ReturnStatus other : EnumSet.of(ReturnStatus.REQUESTED, ReturnStatus.APPROVED, ReturnStatus.REJECTED, ReturnStatus.RECEIVED)) {
            assertThat(ReturnStatus.RECEIVED.canTransitionTo(other)).isFalse();
        }
    }

    @Test
    void rejectedIsTerminal() {
        for (ReturnStatus other : ReturnStatus.values()) {
            assertThat(ReturnStatus.REJECTED.canTransitionTo(other)).isFalse();
        }
    }

    @Test
    void refundedIsTerminal() {
        for (ReturnStatus other : ReturnStatus.values()) {
            assertThat(ReturnStatus.REFUNDED.canTransitionTo(other)).isFalse();
        }
    }
}
