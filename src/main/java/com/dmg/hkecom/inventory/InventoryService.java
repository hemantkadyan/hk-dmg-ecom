package com.dmg.hkecom.inventory;

import com.dmg.hkecom.inventory.dto.InventoryItemResponse;
import com.dmg.hkecom.inventory.dto.LedgerEntryResponse;
import com.dmg.hkecom.inventory.dto.StockAdjustmentRequest;

import java.util.List;

public interface InventoryService {

    InventoryItemResponse adjustStock(Long warehouseId, Long productId, StockAdjustmentRequest request, String actorEmail);

    List<InventoryItemResponse> lowStockReport(Long warehouseId);

    List<LedgerEntryResponse> ledgerFor(Long inventoryItemId);

    int totalAvailability(Long productId);

    List<ReservationAllocation> reserve(List<ReservationRequestLine> lines);

    void release(List<ReservationAllocation> allocations);

    void deductOnShip(List<ReservationAllocation> allocations);
}
