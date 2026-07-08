package com.dmg.hkecom.common.event;

public record StockAdjustedEvent(Long inventoryItemId, Long productId, Long warehouseId,
                                  int quantityChange, String reason, String actorEmail) {
}
