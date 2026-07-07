package com.dmg.hkecom.inventory;

public record ReservationAllocation(Long inventoryItemId, Long productId, Long warehouseId, int quantity) {
}
