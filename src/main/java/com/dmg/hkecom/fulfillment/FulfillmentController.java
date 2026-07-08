package com.dmg.hkecom.fulfillment;

import com.dmg.hkecom.fulfillment.dto.FulfillmentAssignmentResponse;
import com.dmg.hkecom.user.User;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/fulfillment/warehouses/{warehouseId}")
@RequiredArgsConstructor
public class FulfillmentController {

    private final FulfillmentService fulfillmentService;

    @GetMapping("/queue")
    @PreAuthorize("hasRole('ADMIN') or @warehouseAccessGuard.isOwnWarehouse(authentication, #warehouseId)")
    public List<FulfillmentAssignmentResponse> queue(@PathVariable Long warehouseId) {
        return fulfillmentService.queueForWarehouse(warehouseId);
    }

    @PostMapping("/assignments/{assignmentId}/pack")
    @PreAuthorize("hasRole('ADMIN') or @warehouseAccessGuard.isOwnWarehouse(authentication, #warehouseId)")
    public FulfillmentAssignmentResponse pack(@PathVariable Long warehouseId, @PathVariable Long assignmentId,
                                               @AuthenticationPrincipal User user) {
        return fulfillmentService.pack(warehouseId, assignmentId, user.getEmail());
    }

    @PostMapping("/assignments/{assignmentId}/ship")
    @PreAuthorize("hasRole('ADMIN') or @warehouseAccessGuard.isOwnWarehouse(authentication, #warehouseId)")
    public FulfillmentAssignmentResponse ship(@PathVariable Long warehouseId, @PathVariable Long assignmentId,
                                               @AuthenticationPrincipal User user) {
        return fulfillmentService.ship(warehouseId, assignmentId, user.getEmail());
    }

    @PostMapping("/assignments/{assignmentId}/deliver")
    @PreAuthorize("hasRole('ADMIN') or @warehouseAccessGuard.isOwnWarehouse(authentication, #warehouseId)")
    public FulfillmentAssignmentResponse deliver(@PathVariable Long warehouseId, @PathVariable Long assignmentId,
                                                  @AuthenticationPrincipal User user) {
        return fulfillmentService.deliver(warehouseId, assignmentId, user.getEmail());
    }
}
