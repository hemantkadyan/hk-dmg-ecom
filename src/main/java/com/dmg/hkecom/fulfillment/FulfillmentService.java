package com.dmg.hkecom.fulfillment;

import com.dmg.hkecom.fulfillment.dto.FulfillmentAssignmentResponse;

import java.util.List;
import java.util.Set;

public interface FulfillmentService {

    void createAssignmentsForOrder(Long orderId);

    List<FulfillmentAssignmentResponse> queueForWarehouse(Long warehouseId);

    FulfillmentAssignmentResponse pack(Long warehouseId, Long assignmentId, String actorEmail);

    FulfillmentAssignmentResponse ship(Long warehouseId, Long assignmentId, String actorEmail);

    FulfillmentAssignmentResponse deliver(Long warehouseId, Long assignmentId, String actorEmail);

    /**
     * Cancels every non-terminal assignment for the order (PENDING/PACKED -> CANCELLED).
     * Returns the warehouse ids whose assignment was left untouched because it had
     * already shipped (or been delivered) by the time cancellation was requested — the
     * caller uses this to skip inventory release for those warehouses, since stock was
     * already deducted rather than merely reserved.
     */
    Set<Long> cancelAssignmentsForOrder(Long orderId);
}
