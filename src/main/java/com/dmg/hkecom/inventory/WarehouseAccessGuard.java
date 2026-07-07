package com.dmg.hkecom.inventory;

import com.dmg.hkecom.user.User;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * Backs the "admin, or warehouse staff scoped to their own warehouse" authorization
 * rule used on inventory endpoints, referenced from @PreAuthorize SpEL expressions.
 */
@Component("warehouseAccessGuard")
public class WarehouseAccessGuard {

    public boolean isOwnWarehouse(Authentication authentication, Long warehouseId) {
        if (!(authentication.getPrincipal() instanceof User user)) {
            return false;
        }
        return user.getWarehouse() != null && user.getWarehouse().getId().equals(warehouseId);
    }
}
