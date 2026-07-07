package com.dmg.hkecom.warehouse;

import com.dmg.hkecom.warehouse.dto.WarehouseRequest;
import com.dmg.hkecom.warehouse.dto.WarehouseResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface WarehouseService {

    WarehouseResponse create(WarehouseRequest request);

    WarehouseResponse update(Long id, WarehouseRequest request);

    void deactivate(Long id);

    void activate(Long id);

    WarehouseResponse get(Long id);

    Page<WarehouseResponse> list(Pageable pageable);
}
