package com.dmg.hkecom.notification.dto;

import com.dmg.hkecom.notification.NotificationType;

import java.time.Instant;

public record NotificationResponse(Long id, NotificationType type, String message, boolean read, Instant createdAt) {
}
