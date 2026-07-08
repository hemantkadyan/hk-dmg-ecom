package com.dmg.hkecom.notification;

import com.dmg.hkecom.notification.dto.NotificationResponse;
import com.dmg.hkecom.user.User;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    @GetMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    public Page<NotificationResponse> listMine(@AuthenticationPrincipal User user, Pageable pageable) {
        return notificationService.listForCustomer(user.getId(), pageable);
    }

    @PostMapping("/{id}/read")
    @PreAuthorize("hasRole('CUSTOMER')")
    public NotificationResponse markRead(@PathVariable Long id, @AuthenticationPrincipal User user) {
        return notificationService.markRead(id, user.getId());
    }
}
