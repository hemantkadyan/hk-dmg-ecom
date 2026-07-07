package com.dmg.hkecom.user;

import com.dmg.hkecom.common.exception.ConflictException;
import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.user.dto.CreateStaffRequest;
import com.dmg.hkecom.user.dto.UserSummary;
import com.dmg.hkecom.warehouse.Warehouse;
import com.dmg.hkecom.warehouse.WarehouseRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceImplTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private WarehouseRepository warehouseRepository;
    @Mock
    private PasswordEncoder passwordEncoder;

    private UserServiceImpl userService;

    @BeforeEach
    void setUp() {
        userService = new UserServiceImpl(userRepository, warehouseRepository, passwordEncoder);
    }

    @Test
    void getCurrentUserReturnsSummaryForKnownEmail() {
        User user = User.builder().id(1L).email("a@example.com").passwordHash("h").fullName("A").role(Role.CUSTOMER).build();
        when(userRepository.findByEmail("a@example.com")).thenReturn(Optional.of(user));

        UserSummary summary = userService.getCurrentUser("a@example.com");

        assertThat(summary).isEqualTo(new UserSummary(1L, "a@example.com", "A", Role.CUSTOMER, null));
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

        assertThat(result.getContent()).containsExactly(new UserSummary(2L, "b@example.com", "B", Role.ADMIN, null));
    }

    @Test
    void listUsersIncludesWarehouseIdForStaff() {
        Warehouse warehouse = Warehouse.builder().id(7L).name("Main").build();
        User staff = User.builder().id(3L).email("s@example.com").passwordHash("h").fullName("S")
                .role(Role.WAREHOUSE_STAFF).warehouse(warehouse).build();
        Pageable pageable = PageRequest.of(0, 10);
        Page<User> page = new PageImpl<>(List.of(staff), pageable, 1);
        when(userRepository.findAll(pageable)).thenReturn(page);

        Page<UserSummary> result = userService.listUsers(pageable);

        assertThat(result.getContent()).containsExactly(new UserSummary(3L, "s@example.com", "S", Role.WAREHOUSE_STAFF, 7L));
    }

    @Test
    void createStaffCreatesUserBoundToWarehouse() {
        CreateStaffRequest request = new CreateStaffRequest("staff@example.com", "password123", "Staff Member");
        when(warehouseRepository.existsById(7L)).thenReturn(true);
        when(userRepository.existsByEmail("staff@example.com")).thenReturn(false);
        when(passwordEncoder.encode("password123")).thenReturn("hashed");
        Warehouse warehouseRef = Warehouse.builder().id(7L).name("Main").build();
        when(warehouseRepository.getReferenceById(7L)).thenReturn(warehouseRef);

        UserSummary summary = userService.createStaff(7L, request);

        assertThat(summary.email()).isEqualTo("staff@example.com");
        assertThat(summary.role()).isEqualTo(Role.WAREHOUSE_STAFF);
        assertThat(summary.warehouseId()).isEqualTo(7L);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertThat(captor.getValue().getPasswordHash()).isEqualTo("hashed");
    }

    @Test
    void createStaffRejectsUnknownWarehouse() {
        when(warehouseRepository.existsById(99L)).thenReturn(false);

        assertThatThrownBy(() -> userService.createStaff(99L,
                new CreateStaffRequest("staff@example.com", "password123", "Staff")))
                .isInstanceOf(NotFoundException.class);

        verify(userRepository, never()).save(any());
    }

    @Test
    void createStaffRejectsDuplicateEmail() {
        when(warehouseRepository.existsById(7L)).thenReturn(true);
        when(userRepository.existsByEmail("dup@example.com")).thenReturn(true);

        assertThatThrownBy(() -> userService.createStaff(7L,
                new CreateStaffRequest("dup@example.com", "password123", "Staff")))
                .isInstanceOf(ConflictException.class);

        verify(userRepository, never()).save(any());
    }

    @Test
    void createStaffTranslatesConcurrentDuplicateSaveIntoConflict() {
        when(warehouseRepository.existsById(7L)).thenReturn(true);
        when(userRepository.existsByEmail("race@example.com")).thenReturn(false);
        when(passwordEncoder.encode("password123")).thenReturn("hashed");
        when(warehouseRepository.getReferenceById(7L)).thenReturn(Warehouse.builder().id(7L).build());
        when(userRepository.save(any())).thenThrow(new DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> userService.createStaff(7L,
                new CreateStaffRequest("race@example.com", "password123", "Staff")))
                .isInstanceOf(ConflictException.class);
    }
}
