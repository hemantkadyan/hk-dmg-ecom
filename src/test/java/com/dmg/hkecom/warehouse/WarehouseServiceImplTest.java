package com.dmg.hkecom.warehouse;

import com.dmg.hkecom.common.exception.ConflictException;
import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.inventory.InventoryItemRepository;
import com.dmg.hkecom.warehouse.dto.WarehouseRequest;
import com.dmg.hkecom.warehouse.dto.WarehouseResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WarehouseServiceImplTest {

    @Mock
    private WarehouseRepository warehouseRepository;
    @Mock
    private InventoryItemRepository inventoryItemRepository;

    private WarehouseServiceImpl warehouseService;

    @BeforeEach
    void setUp() {
        warehouseService = new WarehouseServiceImpl(warehouseRepository, inventoryItemRepository);
    }

    @Test
    void createsWarehouse() {
        when(warehouseRepository.existsByNameIgnoreCase("Main")).thenReturn(false);

        WarehouseResponse response = warehouseService.create(new WarehouseRequest("Main", "123 St"));

        assertThat(response.name()).isEqualTo("Main");
        assertThat(response.active()).isTrue();
    }

    @Test
    void createRejectsDuplicateName() {
        when(warehouseRepository.existsByNameIgnoreCase("Main")).thenReturn(true);

        assertThatThrownBy(() -> warehouseService.create(new WarehouseRequest("Main", null)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void createTranslatesConcurrentDuplicateSaveIntoConflict() {
        when(warehouseRepository.existsByNameIgnoreCase("Main")).thenReturn(false);
        when(warehouseRepository.save(any())).thenThrow(new DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> warehouseService.create(new WarehouseRequest("Main", null)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void updatesWarehouse() {
        Warehouse existing = Warehouse.builder().id(1L).name("Main").address("Old").build();
        when(warehouseRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(warehouseRepository.existsByNameIgnoreCaseAndIdNot("Main 2", 1L)).thenReturn(false);

        WarehouseResponse response = warehouseService.update(1L, new WarehouseRequest("Main 2", "New Addr"));

        assertThat(response.name()).isEqualTo("Main 2");
        assertThat(response.address()).isEqualTo("New Addr");
    }

    @Test
    void updateRejectsUnknownWarehouse() {
        when(warehouseRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> warehouseService.update(99L, new WarehouseRequest("X", null)))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void updateRejectsDuplicateNameExcludingSelf() {
        Warehouse existing = Warehouse.builder().id(1L).name("Main").build();
        when(warehouseRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(warehouseRepository.existsByNameIgnoreCaseAndIdNot("Other", 1L)).thenReturn(true);

        assertThatThrownBy(() -> warehouseService.update(1L, new WarehouseRequest("Other", null)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void deactivateSetsInactive() {
        Warehouse existing = Warehouse.builder().id(1L).name("Main").active(true).build();
        when(warehouseRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(inventoryItemRepository.existsByWarehouseIdAndOnHandGreaterThan(1L, 0)).thenReturn(false);

        warehouseService.deactivate(1L);

        assertThat(existing.isActive()).isFalse();
        verify(warehouseRepository).save(existing);
    }

    @Test
    void deactivateRejectsUnknownWarehouse() {
        when(warehouseRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> warehouseService.deactivate(99L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void deactivateRejectsWarehouseWithLiveStock() {
        Warehouse existing = Warehouse.builder().id(1L).name("Main").active(true).build();
        when(warehouseRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(inventoryItemRepository.existsByWarehouseIdAndOnHandGreaterThan(1L, 0)).thenReturn(true);

        assertThatThrownBy(() -> warehouseService.deactivate(1L))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void activateSetsActive() {
        Warehouse existing = Warehouse.builder().id(1L).name("Main").active(false).build();
        when(warehouseRepository.findById(1L)).thenReturn(Optional.of(existing));

        warehouseService.activate(1L);

        assertThat(existing.isActive()).isTrue();
        verify(warehouseRepository).save(existing);
    }

    @Test
    void activateRejectsUnknownWarehouse() {
        when(warehouseRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> warehouseService.activate(99L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void getReturnsWarehouseResponse() {
        Warehouse existing = Warehouse.builder().id(1L).name("Main").address("Addr").active(true).build();
        when(warehouseRepository.findById(1L)).thenReturn(Optional.of(existing));

        WarehouseResponse response = warehouseService.get(1L);

        assertThat(response).isEqualTo(new WarehouseResponse(1L, "Main", "Addr", true));
    }

    @Test
    void getThrowsNotFoundForUnknownId() {
        when(warehouseRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> warehouseService.get(99L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void listMapsPageOfEntitiesToResponses() {
        Warehouse existing = Warehouse.builder().id(1L).name("Main").active(true).build();
        Pageable pageable = PageRequest.of(0, 10);
        Page<Warehouse> page = new PageImpl<>(List.of(existing), pageable, 1);
        when(warehouseRepository.findAll(pageable)).thenReturn(page);

        Page<WarehouseResponse> result = warehouseService.list(pageable);

        assertThat(result.getContent()).containsExactly(new WarehouseResponse(1L, "Main", null, true));
    }
}
