package com.dmg.hkecom.inventory;

import com.dmg.hkecom.catalog.ProductService;
import com.dmg.hkecom.catalog.dto.ProductResponse;
import com.dmg.hkecom.common.event.StockAdjustedEvent;
import com.dmg.hkecom.common.exception.BusinessRuleException;
import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.inventory.dto.InventoryItemResponse;
import com.dmg.hkecom.inventory.dto.LedgerEntryResponse;
import com.dmg.hkecom.inventory.dto.StockAdjustmentRequest;
import com.dmg.hkecom.warehouse.WarehouseService;
import com.dmg.hkecom.warehouse.dto.WarehouseResponse;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
    @Mock
    private EntityManager entityManager;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private InventoryServiceImpl inventoryService;

    @BeforeEach
    void setUp() {
        inventoryService = new InventoryServiceImpl(inventoryItemRepository, inventoryLedgerRepository, productService, warehouseService, entityManager, eventPublisher);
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

        ArgumentCaptor<StockAdjustedEvent> eventCaptor = ArgumentCaptor.forClass(StockAdjustedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue().productId()).isEqualTo(1L);
        assertThat(eventCaptor.getValue().warehouseId()).isEqualTo(10L);
        assertThat(eventCaptor.getValue().quantityChange()).isEqualTo(50);
        assertThat(eventCaptor.getValue().actorEmail()).isEqualTo("admin@example.com");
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

    @Test
    void reserveAllocatesFromSingleWarehouseWhenSufficient() {
        InventoryItem stock = item(1L, 1L, 10L, 20, 0);
        when(inventoryItemRepository.findByProductIdForUpdate(1L)).thenReturn(List.of(stock));

        List<ReservationAllocation> allocations = inventoryService.reserve(List.of(new ReservationRequestLine(1L, 5)));

        assertThat(allocations).hasSize(1);
        assertThat(allocations.get(0).quantity()).isEqualTo(5);
        assertThat(allocations.get(0).warehouseId()).isEqualTo(10L);
        assertThat(stock.getReserved()).isEqualTo(5);
    }

    @Test
    void reserveSplitsGreedilyAcrossMultipleWarehousesWhenNoSingleWarehouseSuffices() {
        InventoryItem warehouseA = item(1L, 1L, 10L, 3, 0);
        InventoryItem warehouseB = item(2L, 1L, 20L, 6, 0);
        when(inventoryItemRepository.findByProductIdForUpdate(1L)).thenReturn(List.of(warehouseA, warehouseB));

        List<ReservationAllocation> allocations = inventoryService.reserve(List.of(new ReservationRequestLine(1L, 8)));

        assertThat(allocations).hasSize(2);
        int fromB = allocations.stream().filter(a -> a.warehouseId().equals(20L)).mapToInt(ReservationAllocation::quantity).sum();
        int fromA = allocations.stream().filter(a -> a.warehouseId().equals(10L)).mapToInt(ReservationAllocation::quantity).sum();
        assertThat(fromB).isEqualTo(6);
        assertThat(fromA).isEqualTo(2);
        assertThat(warehouseA.getReserved() + warehouseB.getReserved()).isEqualTo(8);
    }

    @Test
    void reserveTakesEntirelyFromMostAvailableWarehouseWhenItAloneSuffices() {
        InventoryItem warehouseA = item(1L, 1L, 10L, 3, 0);
        InventoryItem warehouseB = item(2L, 1L, 20L, 10, 0);
        when(inventoryItemRepository.findByProductIdForUpdate(1L)).thenReturn(List.of(warehouseA, warehouseB));

        List<ReservationAllocation> allocations = inventoryService.reserve(List.of(new ReservationRequestLine(1L, 8)));

        assertThat(allocations).hasSize(1);
        assertThat(allocations.get(0).warehouseId()).isEqualTo(20L);
        assertThat(allocations.get(0).quantity()).isEqualTo(8);
        assertThat(warehouseA.getReserved()).isEqualTo(0);
        assertThat(warehouseB.getReserved()).isEqualTo(8);
    }

    @Test
    void reserveThrowsInsufficientStockAndAppliesNoChangesWhenAnyLineShortfalls() {
        InventoryItem sufficientStock = item(1L, 1L, 10L, 100, 0);
        InventoryItem insufficientStock = item(2L, 2L, 10L, 1, 0);
        when(inventoryItemRepository.findByProductIdForUpdate(1L)).thenReturn(List.of(sufficientStock));
        when(inventoryItemRepository.findByProductIdForUpdate(2L)).thenReturn(List.of(insufficientStock));

        assertThatThrownBy(() -> inventoryService.reserve(List.of(
                new ReservationRequestLine(1L, 5),
                new ReservationRequestLine(2L, 10))))
                .isInstanceOf(InsufficientStockException.class)
                .satisfies(ex -> {
                    List<ShortfallDetail> shortfalls = ((InsufficientStockException) ex).getShortfalls();
                    assertThat(shortfalls).containsExactly(new ShortfallDetail(2L, 10, 1));
                });

        verify(inventoryItemRepository, never()).save(any());
    }

    @Test
    void releaseDecrementsReservedAndAppendsLedgerEntry() {
        InventoryItem stock = item(1L, 1L, 10L, 20, 5);
        when(inventoryItemRepository.findByProductIdAndWarehouseIdForUpdate(1L, 10L)).thenReturn(Optional.of(stock));

        inventoryService.release(List.of(new InventoryAdjustmentLine(1L, 10L, 5)));

        assertThat(stock.getReserved()).isEqualTo(0);
        ArgumentCaptor<InventoryLedgerEntry> captor = ArgumentCaptor.forClass(InventoryLedgerEntry.class);
        verify(inventoryLedgerRepository).save(captor.capture());
        assertThat(captor.getValue().getType()).isEqualTo(LedgerEntryType.RELEASE);
    }

    @Test
    void releaseRejectsUnknownProductWarehouseCombination() {
        when(inventoryItemRepository.findByProductIdAndWarehouseIdForUpdate(1L, 99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> inventoryService.release(List.of(new InventoryAdjustmentLine(1L, 99L, 5))))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void deductOnShipDecrementsReservedAndOnHand() {
        InventoryItem stock = item(1L, 1L, 10L, 20, 5);
        when(inventoryItemRepository.findByProductIdAndWarehouseIdForUpdate(1L, 10L)).thenReturn(Optional.of(stock));

        inventoryService.deductOnShip(List.of(new InventoryAdjustmentLine(1L, 10L, 5)));

        assertThat(stock.getReserved()).isEqualTo(0);
        assertThat(stock.getOnHand()).isEqualTo(15);
        ArgumentCaptor<InventoryLedgerEntry> captor = ArgumentCaptor.forClass(InventoryLedgerEntry.class);
        verify(inventoryLedgerRepository, times(1)).save(captor.capture());
        assertThat(captor.getValue().getType()).isEqualTo(LedgerEntryType.DEDUCT);
    }

    @Test
    void deductOnShipRejectsUnknownProductWarehouseCombination() {
        when(inventoryItemRepository.findByProductIdAndWarehouseIdForUpdate(1L, 99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> inventoryService.deductOnShip(List.of(new InventoryAdjustmentLine(1L, 99L, 5))))
                .isInstanceOf(NotFoundException.class);
    }
}
