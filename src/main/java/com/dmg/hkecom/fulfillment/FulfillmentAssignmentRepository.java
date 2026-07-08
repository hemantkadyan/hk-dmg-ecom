package com.dmg.hkecom.fulfillment;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface FulfillmentAssignmentRepository extends JpaRepository<FulfillmentAssignment, Long> {

    List<FulfillmentAssignment> findByWarehouseIdAndStatusNotOrderByCreatedAt(Long warehouseId, FulfillmentStatus excludedStatus);

    List<FulfillmentAssignment> findByOrderId(Long orderId);

    @Query("select a.orderId from FulfillmentAssignment a where a.id = :id")
    Optional<Long> findOrderIdById(@Param("id") Long id);

    /**
     * Locks every assignment belonging to an order (not just the one being transitioned)
     * so two staff members transitioning different warehouse assignments of the same
     * order at the same instant serialize instead of racing on the "did all assignments
     * reach this status" aggregation check.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from FulfillmentAssignment a where a.orderId = :orderId")
    List<FulfillmentAssignment> findByOrderIdForUpdate(@Param("orderId") Long orderId);
}
