package com.dmg.hkecom.inventory;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface InventoryItemRepository extends JpaRepository<InventoryItem, Long> {

    List<InventoryItem> findByProductId(Long productId);

    boolean existsByWarehouseIdAndOnHandGreaterThan(Long warehouseId, int onHand);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from InventoryItem i where i.id = :id")
    Optional<InventoryItem> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from InventoryItem i where i.productId = :productId and i.warehouseId = :warehouseId")
    Optional<InventoryItem> findByProductIdAndWarehouseIdForUpdate(@Param("productId") Long productId,
                                                                    @Param("warehouseId") Long warehouseId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from InventoryItem i where i.productId = :productId order by i.id")
    List<InventoryItem> findByProductIdForUpdate(@Param("productId") Long productId);

    @Query("select i from InventoryItem i where i.warehouseId = :warehouseId and (i.onHand - i.reserved) <= i.lowStockThreshold")
    List<InventoryItem> findLowStockByWarehouseId(@Param("warehouseId") Long warehouseId);
}
