package com.dmg.hkecom.notification;

import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.notification.dto.NotificationResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class NotificationServiceImpl implements NotificationService {

    private final NotificationRepository notificationRepository;

    @Override
    @Transactional
    public void create(Long customerId, NotificationType type, String message) {
        notificationRepository.save(Notification.builder()
                .customerId(customerId)
                .type(type)
                .message(message)
                .build());
    }

    @Override
    @Transactional(readOnly = true)
    public Page<NotificationResponse> listForCustomer(Long customerId, Pageable pageable) {
        return notificationRepository.findByCustomerIdOrderByCreatedAtDesc(customerId, pageable).map(this::toResponse);
    }

    @Override
    @Transactional
    public NotificationResponse markRead(Long notificationId, Long customerId) {
        Notification notification = notificationRepository.findByIdAndCustomerId(notificationId, customerId)
                .orElseThrow(() -> NotFoundException.of("Notification", notificationId));
        notification.setRead(true);
        notificationRepository.save(notification);
        return toResponse(notification);
    }

    private NotificationResponse toResponse(Notification notification) {
        return new NotificationResponse(notification.getId(), notification.getType(), notification.getMessage(),
                notification.isRead(), notification.getCreatedAt());
    }
}
