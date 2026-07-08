package com.dmg.hkecom.inventory;

public record InventoryAdjustmentLine(Long productId, Long warehouseId, int quantity) {
}
