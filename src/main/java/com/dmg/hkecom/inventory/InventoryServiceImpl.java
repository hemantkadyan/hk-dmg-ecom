package com.dmg.hkecom.inventory;

import com.dmg.hkecom.catalog.ProductService;
import com.dmg.hkecom.common.event.StockAdjustedEvent;
import com.dmg.hkecom.common.exception.BusinessRuleException;
import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.inventory.dto.InventoryItemResponse;
import com.dmg.hkecom.inventory.dto.LedgerEntryResponse;
import com.dmg.hkecom.inventory.dto.StockAdjustmentRequest;
import com.dmg.hkecom.warehouse.WarehouseService;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
class InventoryServiceImpl implements InventoryService {

    private final InventoryItemRepository inventoryItemRepository;
    private final InventoryLedgerRepository inventoryLedgerRepository;
    private final ProductService productService;
    private final WarehouseService warehouseService;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher eventPublisher;

    @Override
    @Transactional
    public InventoryItemResponse adjustStock(Long warehouseId, Long productId, StockAdjustmentRequest request, String actorEmail) {
        warehouseService.get(warehouseId);
        productService.get(productId);

        InventoryItem item = inventoryItemRepository.findByProductIdAndWarehouseIdForUpdate(productId, warehouseId)
                .map(this::refreshed)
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
        eventPublisher.publishEvent(new StockAdjustedEvent(item.getId(), productId, warehouseId,
                request.quantityChange(), request.reason(), actorEmail));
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

    @Override
    @Transactional
    public List<ReservationAllocation> reserve(List<ReservationRequestLine> lines) {
        List<ReservationRequestLine> sortedLines = lines.stream()
                .sorted(Comparator.comparing(ReservationRequestLine::productId))
                .toList();

        Map<Long, List<InventoryItem>> lockedItemsByProduct = new LinkedHashMap<>();
        List<ShortfallDetail> shortfalls = new ArrayList<>();
        for (ReservationRequestLine line : sortedLines) {
            List<InventoryItem> items = refreshedAll(inventoryItemRepository.findByProductIdForUpdate(line.productId()));
            lockedItemsByProduct.put(line.productId(), items);
            int totalAvailable = items.stream().mapToInt(i -> i.getOnHand() - i.getReserved()).sum();
            if (totalAvailable < line.quantity()) {
                shortfalls.add(new ShortfallDetail(line.productId(), line.quantity(), totalAvailable));
            }
        }

        if (!shortfalls.isEmpty()) {
            throw new InsufficientStockException(shortfalls);
        }

        List<ReservationAllocation> allocations = new ArrayList<>();
        for (ReservationRequestLine line : sortedLines) {
            int remaining = line.quantity();
            List<InventoryItem> items = new ArrayList<>(lockedItemsByProduct.get(line.productId()));
            items.sort(Comparator.comparingInt((InventoryItem i) -> i.getOnHand() - i.getReserved()).reversed());
            for (InventoryItem item : items) {
                if (remaining <= 0) {
                    break;
                }
                // Items are sorted by available stock descending, and the pre-check
                // above already confirmed the sum across all of them covers
                // `remaining`, so the item reached here always has available > 0.
                int available = item.getOnHand() - item.getReserved();
                int take = Math.min(available, remaining);
                item.setReserved(item.getReserved() + take);
                inventoryItemRepository.save(item);
                appendLedgerEntry(item.getId(), LedgerEntryType.RESERVE, take, "Reserved for checkout", null);
                allocations.add(new ReservationAllocation(item.getId(), line.productId(), item.getWarehouseId(), take));
                remaining -= take;
            }
        }
        return allocations;
    }

    @Override
    @Transactional
    public void release(List<InventoryAdjustmentLine> lines) {
        for (InventoryAdjustmentLine line : lines) {
            InventoryItem item = inventoryItemRepository.findByProductIdAndWarehouseIdForUpdate(line.productId(), line.warehouseId())
                    .map(this::refreshed)
                    .orElseThrow(() -> NotFoundException.of("InventoryItem", line.productId() + "@" + line.warehouseId()));
            item.setReserved(item.getReserved() - line.quantity());
            inventoryItemRepository.save(item);
            appendLedgerEntry(item.getId(), LedgerEntryType.RELEASE, -line.quantity(), "Reservation released", null);
        }
    }

    @Override
    @Transactional
    public void deductOnShip(List<InventoryAdjustmentLine> lines) {
        for (InventoryAdjustmentLine line : lines) {
            InventoryItem item = inventoryItemRepository.findByProductIdAndWarehouseIdForUpdate(line.productId(), line.warehouseId())
                    .map(this::refreshed)
                    .orElseThrow(() -> NotFoundException.of("InventoryItem", line.productId() + "@" + line.warehouseId()));
            item.setReserved(item.getReserved() - line.quantity());
            item.setOnHand(item.getOnHand() - line.quantity());
            inventoryItemRepository.save(item);
            appendLedgerEntry(item.getId(), LedgerEntryType.DEDUCT, -line.quantity(), "Shipped", null);
        }
    }

    // Callers (e.g. Checkout, which reads availability via CartService.view() before
    // calling reserve() in the same transaction) may already have this exact row in
    // Hibernate's persistence context from an earlier non-locking read. A locking query
    // for an already-managed entity still acquires the DB lock, but Hibernate returns
    // the cached Java instance as-is rather than re-hydrating its fields — so without an
    // explicit refresh, onHand/reserved here would silently reflect stale, pre-lock
    // values instead of the row's true state at the moment the lock was granted.
    private InventoryItem refreshed(InventoryItem item) {
        entityManager.refresh(item);
        return item;
    }

    private List<InventoryItem> refreshedAll(List<InventoryItem> items) {
        items.forEach(entityManager::refresh);
        return items;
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
