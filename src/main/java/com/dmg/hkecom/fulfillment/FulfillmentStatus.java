package com.dmg.hkecom.fulfillment;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

public enum FulfillmentStatus {
    PENDING, PACKED, SHIPPED, DELIVERED, CANCELLED;

    private static final Map<FulfillmentStatus, Set<FulfillmentStatus>> LEGAL_TRANSITIONS = new EnumMap<>(FulfillmentStatus.class);

    static {
        LEGAL_TRANSITIONS.put(PENDING, EnumSet.of(PACKED, CANCELLED));
        LEGAL_TRANSITIONS.put(PACKED, EnumSet.of(SHIPPED, CANCELLED));
        LEGAL_TRANSITIONS.put(SHIPPED, EnumSet.of(DELIVERED));
        LEGAL_TRANSITIONS.put(DELIVERED, EnumSet.noneOf(FulfillmentStatus.class));
        LEGAL_TRANSITIONS.put(CANCELLED, EnumSet.noneOf(FulfillmentStatus.class));
    }

    public boolean canTransitionTo(FulfillmentStatus target) {
        return LEGAL_TRANSITIONS.get(this).contains(target);
    }
}
