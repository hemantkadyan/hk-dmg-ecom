package com.dmg.hkecom.fulfillment;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;

import static org.assertj.core.api.Assertions.assertThat;

class FulfillmentStatusTest {

    @Test
    void pendingCanTransitionToPackedOrCancelled() {
        assertThat(FulfillmentStatus.PENDING.canTransitionTo(FulfillmentStatus.PACKED)).isTrue();
        assertThat(FulfillmentStatus.PENDING.canTransitionTo(FulfillmentStatus.CANCELLED)).isTrue();
        for (FulfillmentStatus other : EnumSet.of(FulfillmentStatus.SHIPPED, FulfillmentStatus.DELIVERED, FulfillmentStatus.PENDING)) {
            assertThat(FulfillmentStatus.PENDING.canTransitionTo(other)).isFalse();
        }
    }

    @Test
    void packedCanTransitionToShippedOrCancelled() {
        assertThat(FulfillmentStatus.PACKED.canTransitionTo(FulfillmentStatus.SHIPPED)).isTrue();
        assertThat(FulfillmentStatus.PACKED.canTransitionTo(FulfillmentStatus.CANCELLED)).isTrue();
        for (FulfillmentStatus other : EnumSet.of(FulfillmentStatus.PENDING, FulfillmentStatus.PACKED, FulfillmentStatus.DELIVERED)) {
            assertThat(FulfillmentStatus.PACKED.canTransitionTo(other)).isFalse();
        }
    }

    @Test
    void shippedCanOnlyTransitionToDelivered() {
        assertThat(FulfillmentStatus.SHIPPED.canTransitionTo(FulfillmentStatus.DELIVERED)).isTrue();
        for (FulfillmentStatus other : EnumSet.of(FulfillmentStatus.PENDING, FulfillmentStatus.PACKED, FulfillmentStatus.SHIPPED, FulfillmentStatus.CANCELLED)) {
            assertThat(FulfillmentStatus.SHIPPED.canTransitionTo(other)).isFalse();
        }
    }

    @Test
    void deliveredIsTerminal() {
        for (FulfillmentStatus other : FulfillmentStatus.values()) {
            assertThat(FulfillmentStatus.DELIVERED.canTransitionTo(other)).isFalse();
        }
    }

    @Test
    void cancelledIsTerminal() {
        for (FulfillmentStatus other : FulfillmentStatus.values()) {
            assertThat(FulfillmentStatus.CANCELLED.canTransitionTo(other)).isFalse();
        }
    }
}
