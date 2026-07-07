package com.dmg.hkecom.user;

import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.user.dto.UserSummary;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
class UserServiceImpl implements UserService {

    private final UserRepository userRepository;

    @Override
    public UserSummary getCurrentUser(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> NotFoundException.of("User", email));
        return toSummary(user);
    }

    @Override
    public Page<UserSummary> listUsers(Pageable pageable) {
        return userRepository.findAll(pageable).map(this::toSummary);
    }

    private UserSummary toSummary(User user) {
        return new UserSummary(user.getId(), user.getEmail(), user.getFullName(), user.getRole());
    }
}
