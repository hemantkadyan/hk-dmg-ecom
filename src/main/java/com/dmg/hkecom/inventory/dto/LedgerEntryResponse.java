package com.dmg.hkecom.inventory.dto;

import com.dmg.hkecom.inventory.LedgerEntryType;

import java.time.Instant;

public record LedgerEntryResponse(
        Long id,
        LedgerEntryType type,
        int quantityChange,
        String reason,
        String actorEmail,
        Instant createdAt
) {
}
