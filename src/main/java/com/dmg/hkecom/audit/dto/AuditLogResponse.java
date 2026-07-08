package com.dmg.hkecom.audit.dto;

import java.time.Instant;

public record AuditLogResponse(Long id, String actorEmail, String action, String entityType,
                                Long entityId, String payload, Instant createdAt) {
}
