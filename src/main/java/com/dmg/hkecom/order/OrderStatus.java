package com.dmg.hkecom.order;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

public enum OrderStatus {
    PLACED,
    CONFIRMED,
    PACKED,
    SHIPPED,
    DELIVERED,
    RETURNED,
    CANCELLED;

    private static final Map<OrderStatus, Set<OrderStatus>> LEGAL_TRANSITIONS = new EnumMap<>(OrderStatus.class);

    static {
        LEGAL_TRANSITIONS.put(PLACED, EnumSet.of(CONFIRMED, CANCELLED));
        LEGAL_TRANSITIONS.put(CONFIRMED, EnumSet.of(PACKED, CANCELLED));
        LEGAL_TRANSITIONS.put(PACKED, EnumSet.of(SHIPPED));
        LEGAL_TRANSITIONS.put(SHIPPED, EnumSet.of(DELIVERED));
        LEGAL_TRANSITIONS.put(DELIVERED, EnumSet.of(RETURNED));
        LEGAL_TRANSITIONS.put(RETURNED, EnumSet.noneOf(OrderStatus.class));
        LEGAL_TRANSITIONS.put(CANCELLED, EnumSet.noneOf(OrderStatus.class));
    }

    public boolean canTransitionTo(OrderStatus target) {
        return LEGAL_TRANSITIONS.get(this).contains(target);
    }
}
