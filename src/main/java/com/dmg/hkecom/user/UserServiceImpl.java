package com.dmg.hkecom.user;

import com.dmg.hkecom.common.exception.ConflictException;
import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.user.dto.CreateStaffRequest;
import com.dmg.hkecom.user.dto.UserSummary;
import com.dmg.hkecom.warehouse.WarehouseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class UserServiceImpl implements UserService {

    private final UserRepository userRepository;
    private final WarehouseRepository warehouseRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional(readOnly = true)
    public UserSummary getCurrentUser(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> NotFoundException.of("User", email));
        return toSummary(user);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<UserSummary> listUsers(Pageable pageable) {
        return userRepository.findAll(pageable).map(this::toSummary);
    }

    @Override
    @Transactional
    public UserSummary createStaff(Long warehouseId, CreateStaffRequest request) {
        if (!warehouseRepository.existsById(warehouseId)) {
            throw NotFoundException.of("Warehouse", warehouseId);
        }
        if (userRepository.existsByEmail(request.email())) {
            throw new ConflictException("An account with email %s already exists".formatted(request.email()));
        }
        User staff = User.builder()
                .email(request.email())
                .passwordHash(passwordEncoder.encode(request.password()))
                .fullName(request.fullName())
                .role(Role.WAREHOUSE_STAFF)
                .warehouse(warehouseRepository.getReferenceById(warehouseId))
                .build();
        try {
            userRepository.save(staff);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("An account with email %s already exists".formatted(request.email()));
        }
        return toSummary(staff);
    }

    private UserSummary toSummary(User user) {
        Long warehouseId = user.getWarehouse() != null ? user.getWarehouse().getId() : null;
        return new UserSummary(user.getId(), user.getEmail(), user.getFullName(), user.getRole(), warehouseId);
    }
}
