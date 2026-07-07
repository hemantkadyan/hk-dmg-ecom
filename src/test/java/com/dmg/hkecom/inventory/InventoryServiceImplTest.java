package com.dmg.hkecom.inventory;

import com.dmg.hkecom.catalog.ProductService;
import com.dmg.hkecom.catalog.dto.ProductResponse;
import com.dmg.hkecom.common.exception.BusinessRuleException;
import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.inventory.dto.InventoryItemResponse;
import com.dmg.hkecom.inventory.dto.LedgerEntryResponse;
import com.dmg.hkecom.inventory.dto.StockAdjustmentRequest;
import com.dmg.hkecom.warehouse.WarehouseService;
import com.dmg.hkecom.warehouse.dto.WarehouseResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InventoryServiceImplTest {

    @Mock
    private InventoryItemRepository inventoryItemRepository;
    @Mock
    private InventoryLedgerRepository inventoryLedgerRepository;
    @Mock
    private ProductService productService;
    @Mock
    private WarehouseService warehouseService;

    private InventoryServiceImpl inventoryService;

    @BeforeEach
    void setUp() {
        inventoryService = new InventoryServiceImpl(inventoryItemRepository, inventoryLedgerRepository, productService, warehouseService);
    }

    private InventoryItem item(Long id, Long productId, Long warehouseId, int onHand, int reserved) {
        return InventoryItem.builder().id(id).productId(productId).warehouseId(warehouseId).onHand(onHand).reserved(reserved).build();
    }

    @Test
    void adjustStockCreatesNewItemWhenNoneExists() {
        when(warehouseService.get(10L)).thenReturn(new WarehouseResponse(10L, "Main", null, true));
        when(productService.get(1L)).thenReturn(new ProductResponse(1L, "SKU", "N", null, java.math.BigDecimal.ONE, 2L, true));
        when(inventoryItemRepository.findByProductIdAndWarehouseIdForUpdate(1L, 10L)).thenReturn(Optional.empty());

        InventoryItemResponse response = inventoryService.adjustStock(10L, 1L, new StockAdjustmentRequest(50, "Initial stock"), "admin@example.com");

        assertThat(response.onHand()).isEqualTo(50);
        assertThat(response.available()).isEqualTo(50);
        verify(inventoryLedgerRepository).save(any());
    }

    @Test
    void adjustStockUpdatesExistingItem() {
        when(warehouseService.get(10L)).thenReturn(new WarehouseResponse(10L, "Main", null, true));
        when(productService.get(1L)).thenReturn(new ProductResponse(1L, "SKU", "N", null, java.math.BigDecimal.ONE, 2L, true));
        InventoryItem existing = item(100L, 1L, 10L, 20, 5);
        when(inventoryItemRepository.findByProductIdAndWarehouseIdForUpdate(1L, 10L)).thenReturn(Optional.of(existing));

        InventoryItemResponse response = inventoryService.adjustStock(10L, 1L, new StockAdjustmentRequest(-10, "Damaged stock"), "admin@example.com");

        assertThat(response.onHand()).isEqualTo(10);
        assertThat(response.reserved()).isEqualTo(5);
        assertThat(response.available()).isEqualTo(5);
    }

    @Test
    void adjustStockRejectsNegativeResultingOnHand() {
        when(warehouseService.get(10L)).thenReturn(new WarehouseResponse(10L, "Main", null, true));
        when(productService.get(1L)).thenReturn(new ProductResponse(1L, "SKU", "N", null, java.math.BigDecimal.ONE, 2L, true));
        InventoryItem existing = item(100L, 1L, 10L, 5, 0);
        when(inventoryItemRepository.findByProductIdAndWarehouseIdForUpdate(1L, 10L)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> inventoryService.adjustStock(10L, 1L, new StockAdjustmentRequest(-10, "reason"), "a@example.com"))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void adjustStockRejectsReducingBelowReserved() {
        when(warehouseService.get(10L)).thenReturn(new WarehouseResponse(10L, "Main", null, true));
        when(productService.get(1L)).thenReturn(new ProductResponse(1L, "SKU", "N", null, java.math.BigDecimal.ONE, 2L, true));
        InventoryItem existing = item(100L, 1L, 10L, 10, 8);
        when(inventoryItemRepository.findByProductIdAndWarehouseIdForUpdate(1L, 10L)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> inventoryService.adjustStock(10L, 1L, new StockAdjustmentRequest(-5, "reason"), "a@example.com"))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void adjustStockTranslatesConcurrentInitializationRaceIntoBusinessRuleException() {
        when(warehouseService.get(10L)).thenReturn(new WarehouseResponse(10L, "Main", null, true));
        when(productService.get(1L)).thenReturn(new ProductResponse(1L, "SKU", "N", null, java.math.BigDecimal.ONE, 2L, true));
        when(inventoryItemRepository.findByProductIdAndWarehouseIdForUpdate(1L, 10L)).thenReturn(Optional.empty());
        when(inventoryItemRepository.save(any())).thenThrow(new DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> inventoryService.adjustStock(10L, 1L, new StockAdjustmentRequest(10, "reason"), "a@example.com"))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void lowStockReportValidatesWarehouseAndMapsResults() {
        when(warehouseService.get(10L)).thenReturn(new WarehouseResponse(10L, "Main", null, true));
        InventoryItem lowItem = item(1L, 1L, 10L, 2, 0);
        when(inventoryItemRepository.findLowStockByWarehouseId(10L)).thenReturn(List.of(lowItem));

        List<InventoryItemResponse> report = inventoryService.lowStockReport(10L);

        assertThat(report).hasSize(1);
        assertThat(report.get(0).available()).isEqualTo(2);
    }

    @Test
    void ledgerForReturnsEntriesForKnownItem() {
        when(inventoryItemRepository.existsById(1L)).thenReturn(true);
        InventoryLedgerEntry entry = InventoryLedgerEntry.builder().id(5L).inventoryItemId(1L)
                .type(LedgerEntryType.ADJUSTMENT).quantityChange(10).reason("restock").build();
        when(inventoryLedgerRepository.findByInventoryItemIdOrderByCreatedAtDesc(1L)).thenReturn(List.of(entry));

        List<LedgerEntryResponse> ledger = inventoryService.ledgerFor(1L);

        assertThat(ledger).hasSize(1);
        assertThat(ledger.get(0).type()).isEqualTo(LedgerEntryType.ADJUSTMENT);
    }

    @Test
    void ledgerForRejectsUnknownInventoryItem() {
        when(inventoryItemRepository.existsById(99L)).thenReturn(false);

        assertThatThrownBy(() -> inventoryService.ledgerFor(99L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void totalAvailabilitySumsAcrossWarehouses() {
        when(productService.get(1L)).thenReturn(new ProductResponse(1L, "SKU", "N", null, java.math.BigDecimal.ONE, 2L, true));
        when(inventoryItemRepository.findByProductId(1L)).thenReturn(List.of(
                item(1L, 1L, 10L, 10, 3),
                item(2L, 1L, 20L, 5, 0)
        ));

        int total = inventoryService.totalAvailability(1L);

        assertThat(total).isEqualTo(12);
    }
}
