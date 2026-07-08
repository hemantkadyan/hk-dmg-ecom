package com.dmg.hkecom.notification;

import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.notification.dto.NotificationResponse;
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
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceImplTest {

    @Mock
    private NotificationRepository notificationRepository;

    private NotificationServiceImpl notificationService;

    @BeforeEach
    void setUp() {
        notificationService = new NotificationServiceImpl(notificationRepository);
    }

    @Test
    void createSavesNotificationForCustomer() {
        notificationService.create(1L, NotificationType.ORDER_PLACED, "Your order #5 has been placed");

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(captor.capture());
        assertThat(captor.getValue().getCustomerId()).isEqualTo(1L);
        assertThat(captor.getValue().getType()).isEqualTo(NotificationType.ORDER_PLACED);
        assertThat(captor.getValue().getMessage()).isEqualTo("Your order #5 has been placed");
        assertThat(captor.getValue().isRead()).isFalse();
    }

    @Test
    void listForCustomerMapsPageOfEntitiesToResponses() {
        Notification notification = Notification.builder().id(1L).customerId(1L)
                .type(NotificationType.ORDER_PLACED).message("Hi").build();
        Pageable pageable = PageRequest.of(0, 10);
        Page<Notification> page = new PageImpl<>(List.of(notification), pageable, 1);
        when(notificationRepository.findByCustomerIdOrderByCreatedAtDesc(1L, pageable)).thenReturn(page);

        Page<NotificationResponse> result = notificationService.listForCustomer(1L, pageable);

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).message()).isEqualTo("Hi");
    }

    @Test
    void markReadUpdatesOwnedNotification() {
        Notification notification = Notification.builder().id(1L).customerId(1L)
                .type(NotificationType.ORDER_PLACED).message("Hi").build();
        when(notificationRepository.findByIdAndCustomerId(1L, 1L)).thenReturn(Optional.of(notification));

        NotificationResponse response = notificationService.markRead(1L, 1L);

        assertThat(response.read()).isTrue();
        verify(notificationRepository).save(notification);
    }

    @Test
    void markReadRejectsUnknownOrUnownedNotification() {
        when(notificationRepository.findByIdAndCustomerId(99L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> notificationService.markRead(99L, 1L))
                .isInstanceOf(NotFoundException.class);
    }
}
