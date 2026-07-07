package com.dmg.hkecom.inventory;

import com.dmg.hkecom.catalog.ProductService;
import com.dmg.hkecom.common.exception.BusinessRuleException;
import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.inventory.dto.InventoryItemResponse;
import com.dmg.hkecom.inventory.dto.LedgerEntryResponse;
import com.dmg.hkecom.inventory.dto.StockAdjustmentRequest;
import com.dmg.hkecom.warehouse.WarehouseService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
class InventoryServiceImpl implements InventoryService {

    private final InventoryItemRepository inventoryItemRepository;
    private final InventoryLedgerRepository inventoryLedgerRepository;
    private final ProductService productService;
    private final WarehouseService warehouseService;

    @Override
    @Transactional
    public InventoryItemResponse adjustStock(Long warehouseId, Long productId, StockAdjustmentRequest request, String actorEmail) {
        warehouseService.get(warehouseId);
        productService.get(productId);

        InventoryItem item = inventoryItemRepository.findByProductIdAndWarehouseIdForUpdate(productId, warehouseId)
                .orElseGet(() -> InventoryItem.builder().productId(productId).warehouseId(warehouseId).build());

        int newOnHand = item.getOnHand() + request.quantityChange();
        if (newOnHand < 0) {
            throw new BusinessRuleException("Adjustment would result in negative stock");
        }
        if (newOnHand < item.getReserved()) {
            throw new BusinessRuleException("Adjustment would reduce stock below already-reserved quantity");
        }
        item.setOnHand(newOnHand);
        try {
            inventoryItemRepository.save(item);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessRuleException("Concurrent stock initialization for this product/warehouse; please retry");
        }
        appendLedgerEntry(item.getId(), LedgerEntryType.ADJUSTMENT, request.quantityChange(), request.reason(), actorEmail);
        return toResponse(item);
    }

    @Override
    @Transactional(readOnly = true)
    public List<InventoryItemResponse> lowStockReport(Long warehouseId) {
        warehouseService.get(warehouseId);
        return inventoryItemRepository.findLowStockByWarehouseId(warehouseId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerEntryResponse> ledgerFor(Long inventoryItemId) {
        if (!inventoryItemRepository.existsById(inventoryItemId)) {
            throw NotFoundException.of("InventoryItem", inventoryItemId);
        }
        return inventoryLedgerRepository.findByInventoryItemIdOrderByCreatedAtDesc(inventoryItemId).stream()
                .map(entry -> new LedgerEntryResponse(entry.getId(), entry.getType(), entry.getQuantityChange(),
                        entry.getReason(), entry.getActorEmail(), entry.getCreatedAt()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public int totalAvailability(Long productId) {
        productService.get(productId);
        return inventoryItemRepository.findByProductId(productId).stream()
                .mapToInt(item -> item.getOnHand() - item.getReserved())
                .sum();
    }

    private void appendLedgerEntry(Long inventoryItemId, LedgerEntryType type, int quantityChange, String reason, String actorEmail) {
        InventoryLedgerEntry entry = InventoryLedgerEntry.builder()
                .inventoryItemId(inventoryItemId)
                .type(type)
                .quantityChange(quantityChange)
                .reason(reason)
                .actorEmail(actorEmail)
                .build();
        inventoryLedgerRepository.save(entry);
    }

    private InventoryItemResponse toResponse(InventoryItem item) {
        return new InventoryItemResponse(item.getId(), item.getProductId(), item.getWarehouseId(),
                item.getOnHand(), item.getReserved(), item.getOnHand() - item.getReserved(), item.getLowStockThreshold());
    }
}
