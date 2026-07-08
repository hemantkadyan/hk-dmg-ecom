package com.dmg.hkecom.notification;

import com.dmg.hkecom.notification.dto.NotificationResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface NotificationService {

    void create(Long customerId, NotificationType type, String message);

    Page<NotificationResponse> listForCustomer(Long customerId, Pageable pageable);

    NotificationResponse markRead(Long notificationId, Long customerId);
}
