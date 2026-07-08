package com.dmg.hkecom.fulfillment;

import com.dmg.hkecom.fulfillment.dto.FulfillmentAssignmentResponse;

import java.util.List;

public interface FulfillmentService {

    void createAssignmentsForOrder(Long orderId);

    List<FulfillmentAssignmentResponse> queueForWarehouse(Long warehouseId);

    FulfillmentAssignmentResponse pack(Long warehouseId, Long assignmentId, String actorEmail);

    FulfillmentAssignmentResponse ship(Long warehouseId, Long assignmentId, String actorEmail);

    FulfillmentAssignmentResponse deliver(Long warehouseId, Long assignmentId, String actorEmail);
}
