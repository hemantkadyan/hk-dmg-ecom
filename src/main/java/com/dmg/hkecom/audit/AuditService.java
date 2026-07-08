package com.dmg.hkecom.audit;

import com.dmg.hkecom.audit.dto.AuditLogResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface AuditService {

    void record(String actorEmail, String action, String entityType, Long entityId, String payload);

    Page<AuditLogResponse> search(String entityType, String actorEmail, Pageable pageable);
}
