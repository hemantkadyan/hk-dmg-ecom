package com.dmg.hkecom.user;

import com.dmg.hkecom.user.dto.UserSummary;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @GetMapping("/me")
    public UserSummary me(@AuthenticationPrincipal User user) {
        return userService.getCurrentUser(user.getEmail());
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public Page<UserSummary> listUsers(Pageable pageable) {
        return userService.listUsers(pageable);
    }
}
