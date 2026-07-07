package com.dmg.hkecom.inventory;

import com.dmg.hkecom.inventory.dto.InventoryItemResponse;
import com.dmg.hkecom.inventory.dto.LedgerEntryResponse;
import com.dmg.hkecom.inventory.dto.StockAdjustmentRequest;
import com.dmg.hkecom.user.User;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/inventory")
@RequiredArgsConstructor
public class InventoryController {

    private final InventoryService inventoryService;

    @PostMapping("/warehouses/{warehouseId}/products/{productId}/adjust")
    @PreAuthorize("hasRole('ADMIN') or @warehouseAccessGuard.isOwnWarehouse(authentication, #warehouseId)")
    public InventoryItemResponse adjust(@PathVariable Long warehouseId,
                                         @PathVariable Long productId,
                                         @Valid @RequestBody StockAdjustmentRequest request,
                                         @AuthenticationPrincipal User user) {
        return inventoryService.adjustStock(warehouseId, productId, request, user.getEmail());
    }

    @GetMapping("/warehouses/{warehouseId}/low-stock")
    @PreAuthorize("hasRole('ADMIN') or @warehouseAccessGuard.isOwnWarehouse(authentication, #warehouseId)")
    public List<InventoryItemResponse> lowStock(@PathVariable Long warehouseId) {
        return inventoryService.lowStockReport(warehouseId);
    }

    @GetMapping("/items/{inventoryItemId}/ledger")
    @PreAuthorize("hasRole('ADMIN')")
    public List<LedgerEntryResponse> ledger(@PathVariable Long inventoryItemId) {
        return inventoryService.ledgerFor(inventoryItemId);
    }
}
