package com.dmg.hkecom.warehouse;

import com.dmg.hkecom.common.exception.ConflictException;
import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.inventory.InventoryItemRepository;
import com.dmg.hkecom.warehouse.dto.WarehouseRequest;
import com.dmg.hkecom.warehouse.dto.WarehouseResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class WarehouseServiceImpl implements WarehouseService {

    private final WarehouseRepository warehouseRepository;
    private final InventoryItemRepository inventoryItemRepository;

    @Override
    @Transactional
    public WarehouseResponse create(WarehouseRequest request) {
        if (warehouseRepository.existsByNameIgnoreCase(request.name())) {
            throw new ConflictException("A warehouse named '%s' already exists".formatted(request.name()));
        }
        Warehouse warehouse = Warehouse.builder()
                .name(request.name())
                .address(request.address())
                .active(true)
                .build();
        saveOrTranslateConflict(warehouse, request.name());
        return toResponse(warehouse);
    }

    @Override
    @Transactional
    public WarehouseResponse update(Long id, WarehouseRequest request) {
        Warehouse warehouse = warehouseRepository.findById(id)
                .orElseThrow(() -> NotFoundException.of("Warehouse", id));
        if (warehouseRepository.existsByNameIgnoreCaseAndIdNot(request.name(), id)) {
            throw new ConflictException("A warehouse named '%s' already exists".formatted(request.name()));
        }
        warehouse.setName(request.name());
        warehouse.setAddress(request.address());
        saveOrTranslateConflict(warehouse, request.name());
        return toResponse(warehouse);
    }

    @Override
    @Transactional
    public void deactivate(Long id) {
        Warehouse warehouse = warehouseRepository.findById(id)
                .orElseThrow(() -> NotFoundException.of("Warehouse", id));
        if (inventoryItemRepository.existsByWarehouseIdAndOnHandGreaterThan(id, 0)) {
            throw new ConflictException("Warehouse has live stock and cannot be deactivated");
        }
        warehouse.setActive(false);
        warehouseRepository.save(warehouse);
    }

    @Override
    @Transactional
    public void activate(Long id) {
        Warehouse warehouse = warehouseRepository.findById(id)
                .orElseThrow(() -> NotFoundException.of("Warehouse", id));
        warehouse.setActive(true);
        warehouseRepository.save(warehouse);
    }

    @Override
    @Transactional(readOnly = true)
    public WarehouseResponse get(Long id) {
        return warehouseRepository.findById(id)
                .map(this::toResponse)
                .orElseThrow(() -> NotFoundException.of("Warehouse", id));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<WarehouseResponse> list(Pageable pageable) {
        return warehouseRepository.findAll(pageable).map(this::toResponse);
    }

    private void saveOrTranslateConflict(Warehouse warehouse, String name) {
        try {
            warehouseRepository.save(warehouse);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("A warehouse named '%s' already exists".formatted(name));
        }
    }

    private WarehouseResponse toResponse(Warehouse warehouse) {
        return new WarehouseResponse(warehouse.getId(), warehouse.getName(), warehouse.getAddress(), warehouse.isActive());
    }
}
