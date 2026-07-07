package com.dmg.hkecom.inventory;

import com.dmg.hkecom.user.Role;
import com.dmg.hkecom.user.User;
import com.dmg.hkecom.warehouse.Warehouse;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;

import static org.assertj.core.api.Assertions.assertThat;

class WarehouseAccessGuardTest {

    private final WarehouseAccessGuard guard = new WarehouseAccessGuard();

    @Test
    void allowsStaffAssignedToTheGivenWarehouse() {
        Warehouse warehouse = Warehouse.builder().id(10L).name("Main").build();
        User staff = User.builder().id(1L).email("s@example.com").passwordHash("h").fullName("S")
                .role(Role.WAREHOUSE_STAFF).warehouse(warehouse).build();
        Authentication authentication = new UsernamePasswordAuthenticationToken(staff, null, staff.getAuthorities());

        assertThat(guard.isOwnWarehouse(authentication, 10L)).isTrue();
    }

    @Test
    void deniesStaffAssignedToADifferentWarehouse() {
        Warehouse warehouse = Warehouse.builder().id(10L).name("Main").build();
        User staff = User.builder().id(1L).email("s@example.com").passwordHash("h").fullName("S")
                .role(Role.WAREHOUSE_STAFF).warehouse(warehouse).build();
        Authentication authentication = new UsernamePasswordAuthenticationToken(staff, null, staff.getAuthorities());

        assertThat(guard.isOwnWarehouse(authentication, 99L)).isFalse();
    }

    @Test
    void deniesStaffWithNoWarehouseAssigned() {
        User staff = User.builder().id(1L).email("s@example.com").passwordHash("h").fullName("S")
                .role(Role.WAREHOUSE_STAFF).build();
        Authentication authentication = new UsernamePasswordAuthenticationToken(staff, null, staff.getAuthorities());

        assertThat(guard.isOwnWarehouse(authentication, 10L)).isFalse();
    }

    @Test
    void deniesWhenPrincipalIsNotAUser() {
        Authentication authentication = new TestingAuthenticationToken("not-a-user", null);

        assertThat(guard.isOwnWarehouse(authentication, 10L)).isFalse();
    }
}
