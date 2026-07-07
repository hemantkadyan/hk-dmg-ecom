package com.dmg.hkecom.user.dto;

import com.dmg.hkecom.user.Role;

public record UserSummary(Long id, String email, String fullName, Role role, Long warehouseId) {
}
