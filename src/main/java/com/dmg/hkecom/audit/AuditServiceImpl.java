package com.dmg.hkecom.audit;

import com.dmg.hkecom.audit.dto.AuditLogResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class AuditServiceImpl implements AuditService {

    private final AuditLogRepository auditLogRepository;

    @Override
    @Transactional
    public void record(String actorEmail, String action, String entityType, Long entityId, String payload) {
        auditLogRepository.save(AuditLog.builder()
                .actorEmail(actorEmail)
                .action(action)
                .entityType(entityType)
                .entityId(entityId)
                .payload(payload)
                .build());
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AuditLogResponse> search(String entityType, String actorEmail, Pageable pageable) {
        return auditLogRepository.search(entityType, actorEmail, pageable).map(this::toResponse);
    }

    private AuditLogResponse toResponse(AuditLog log) {
        return new AuditLogResponse(log.getId(), log.getActorEmail(), log.getAction(), log.getEntityType(),
                log.getEntityId(), log.getPayload(), log.getCreatedAt());
    }
}
