package com.dmg.hkecom.audit;

import com.dmg.hkecom.audit.dto.AuditLogResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuditServiceImplTest {

    @Mock
    private AuditLogRepository auditLogRepository;

    private AuditServiceImpl auditService;

    @BeforeEach
    void setUp() {
        auditService = new AuditServiceImpl(auditLogRepository);
    }

    @Test
    void recordSavesAuditLogEntry() {
        auditService.record("admin@example.com", "ORDER_PLACED", "Order", 5L, "{\"totalAmount\":100.00}");

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).save(captor.capture());
        assertThat(captor.getValue().getActorEmail()).isEqualTo("admin@example.com");
        assertThat(captor.getValue().getAction()).isEqualTo("ORDER_PLACED");
        assertThat(captor.getValue().getEntityType()).isEqualTo("Order");
        assertThat(captor.getValue().getEntityId()).isEqualTo(5L);
        assertThat(captor.getValue().getPayload()).isEqualTo("{\"totalAmount\":100.00}");
    }

    @Test
    void searchMapsPageOfEntitiesToResponses() {
        AuditLog entry = AuditLog.builder().id(1L).actorEmail("admin@example.com").action("ORDER_PLACED")
                .entityType("Order").entityId(5L).payload("{}").build();
        Pageable pageable = PageRequest.of(0, 10);
        Page<AuditLog> page = new PageImpl<>(List.of(entry), pageable, 1);
        when(auditLogRepository.search("Order", "admin@example.com", pageable)).thenReturn(page);

        Page<AuditLogResponse> result = auditService.search("Order", "admin@example.com", pageable);

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).action()).isEqualTo("ORDER_PLACED");
    }
}
