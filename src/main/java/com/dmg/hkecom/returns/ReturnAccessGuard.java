package com.dmg.hkecom.returns;

import com.dmg.hkecom.user.User;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

@Component("returnAccessGuard")
@RequiredArgsConstructor
public class ReturnAccessGuard {

    private final ReturnRequestRepository returnRequestRepository;

    public boolean isOwner(Authentication authentication, Long returnId) {
        if (!(authentication.getPrincipal() instanceof User user)) {
            return false;
        }
        return returnRequestRepository.findById(returnId)
                .map(r -> r.getCustomerId().equals(user.getId()))
                .orElse(false);
    }
}
