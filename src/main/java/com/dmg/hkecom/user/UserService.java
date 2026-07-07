package com.dmg.hkecom.user;

import com.dmg.hkecom.user.dto.UserSummary;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface UserService {

    UserSummary getCurrentUser(String email);

    Page<UserSummary> listUsers(Pageable pageable);
}
