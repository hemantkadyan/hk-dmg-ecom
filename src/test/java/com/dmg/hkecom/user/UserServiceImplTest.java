package com.dmg.hkecom.user;

import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.user.dto.UserSummary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceImplTest {

    @Mock
    private UserRepository userRepository;

    private UserServiceImpl userService;

    @BeforeEach
    void setUp() {
        userService = new UserServiceImpl(userRepository);
    }

    @Test
    void getCurrentUserReturnsSummaryForKnownEmail() {
        User user = User.builder().id(1L).email("a@example.com").passwordHash("h").fullName("A").role(Role.CUSTOMER).build();
        when(userRepository.findByEmail("a@example.com")).thenReturn(Optional.of(user));

        UserSummary summary = userService.getCurrentUser("a@example.com");

        assertThat(summary).isEqualTo(new UserSummary(1L, "a@example.com", "A", Role.CUSTOMER));
    }

    @Test
    void getCurrentUserThrowsNotFoundForUnknownEmail() {
        when(userRepository.findByEmail("missing@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getCurrentUser("missing@example.com"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void listUsersMapsPageOfEntitiesToSummaries() {
        User user = User.builder().id(2L).email("b@example.com").passwordHash("h").fullName("B").role(Role.ADMIN).build();
        Pageable pageable = PageRequest.of(0, 10);
        Page<User> page = new PageImpl<>(List.of(user), pageable, 1);
        when(userRepository.findAll(pageable)).thenReturn(page);

        Page<UserSummary> result = userService.listUsers(pageable);

        assertThat(result.getContent()).containsExactly(new UserSummary(2L, "b@example.com", "B", Role.ADMIN));
    }
}
