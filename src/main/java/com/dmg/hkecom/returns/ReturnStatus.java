package com.dmg.hkecom.returns;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

public enum ReturnStatus {
    REQUESTED, APPROVED, REJECTED, RECEIVED, REFUNDED;

    private static final Map<ReturnStatus, Set<ReturnStatus>> LEGAL_TRANSITIONS = new EnumMap<>(ReturnStatus.class);

    static {
        LEGAL_TRANSITIONS.put(REQUESTED, EnumSet.of(APPROVED, REJECTED));
        LEGAL_TRANSITIONS.put(APPROVED, EnumSet.of(RECEIVED));
        LEGAL_TRANSITIONS.put(REJECTED, EnumSet.noneOf(ReturnStatus.class));
        LEGAL_TRANSITIONS.put(RECEIVED, EnumSet.of(REFUNDED));
        LEGAL_TRANSITIONS.put(REFUNDED, EnumSet.noneOf(ReturnStatus.class));
    }

    public boolean canTransitionTo(ReturnStatus target) {
        return LEGAL_TRANSITIONS.get(this).contains(target);
    }
}
