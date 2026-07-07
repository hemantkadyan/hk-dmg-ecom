package com.dmg.hkecom.inventory.dto;

public record InventoryItemResponse(
        Long id,
        Long productId,
        Long warehouseId,
        int onHand,
        int reserved,
        int available,
        int lowStockThreshold
) {
}
