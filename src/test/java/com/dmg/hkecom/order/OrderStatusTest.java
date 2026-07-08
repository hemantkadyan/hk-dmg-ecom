package com.dmg.hkecom.order;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OrderStatusTest {

    @Test
    void placedCanTransitionToConfirmedOrCancelled() {
        assertThat(OrderStatus.PLACED.canTransitionTo(OrderStatus.CONFIRMED)).isTrue();
        assertThat(OrderStatus.PLACED.canTransitionTo(OrderStatus.CANCELLED)).isTrue();
        assertThat(OrderStatus.PLACED.canTransitionTo(OrderStatus.PACKED)).isFalse();
        assertThat(OrderStatus.PLACED.canTransitionTo(OrderStatus.PLACED)).isFalse();
    }

    @Test
    void confirmedCanTransitionToPackedOrCancelled() {
        assertThat(OrderStatus.CONFIRMED.canTransitionTo(OrderStatus.PACKED)).isTrue();
        assertThat(OrderStatus.CONFIRMED.canTransitionTo(OrderStatus.CANCELLED)).isTrue();
        assertThat(OrderStatus.CONFIRMED.canTransitionTo(OrderStatus.SHIPPED)).isFalse();
    }

    @Test
    void packedCanOnlyTransitionToShipped() {
        assertThat(OrderStatus.PACKED.canTransitionTo(OrderStatus.SHIPPED)).isTrue();
        assertThat(OrderStatus.PACKED.canTransitionTo(OrderStatus.CANCELLED)).isFalse();
        assertThat(OrderStatus.PACKED.canTransitionTo(OrderStatus.DELIVERED)).isFalse();
    }

    @Test
    void shippedCanOnlyTransitionToDelivered() {
        assertThat(OrderStatus.SHIPPED.canTransitionTo(OrderStatus.DELIVERED)).isTrue();
        assertThat(OrderStatus.SHIPPED.canTransitionTo(OrderStatus.PACKED)).isFalse();
    }

    @Test
    void deliveredCanOnlyTransitionToReturned() {
        assertThat(OrderStatus.DELIVERED.canTransitionTo(OrderStatus.RETURNED)).isTrue();
        assertThat(OrderStatus.DELIVERED.canTransitionTo(OrderStatus.CANCELLED)).isFalse();
    }

    @Test
    void cancelledAndReturnedAreTerminal() {
        for (OrderStatus target : OrderStatus.values()) {
            assertThat(OrderStatus.CANCELLED.canTransitionTo(target)).isFalse();
            assertThat(OrderStatus.RETURNED.canTransitionTo(target)).isFalse();
        }
    }
}
