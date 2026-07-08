package com.dmg.hkecom.order;

/**
 * Full lifecycle defined now even though only PLACED is reachable until the state
 * machine and transition rules land — avoids a later migration to widen the enum.
 */
public enum OrderStatus {
    PLACED,
    CONFIRMED,
    PACKED,
    SHIPPED,
    DELIVERED,
    RETURNED,
    CANCELLED
}
