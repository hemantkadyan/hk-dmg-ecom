package com.dmg.hkecom.fulfillment;

import com.dmg.hkecom.common.exception.BusinessRuleException;
import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.fulfillment.dto.FulfillmentAssignmentResponse;
import com.dmg.hkecom.inventory.InventoryAdjustmentLine;
import com.dmg.hkecom.inventory.InventoryService;
import com.dmg.hkecom.order.OrderService;
import com.dmg.hkecom.order.OrderStatus;
import com.dmg.hkecom.order.WarehouseAllocationLine;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
class FulfillmentServiceImpl implements FulfillmentService {

    private final FulfillmentAssignmentRepository assignmentRepository;
    private final ShipmentRepository shipmentRepository;
    private final OrderService orderService;
    private final InventoryService inventoryService;

    @Override
    @Transactional
    public void createAssignmentsForOrder(Long orderId) {
        Set<Long> warehouseIds = orderService.getWarehouseIdsForOrder(orderId);
        for (Long warehouseId : warehouseIds) {
            assignmentRepository.save(FulfillmentAssignment.builder()
                    .orderId(orderId)
                    .warehouseId(warehouseId)
                    .status(FulfillmentStatus.PENDING)
                    .build());
        }
        orderService.transition(orderId, OrderStatus.CONFIRMED, "SYSTEM");
    }

    @Override
    @Transactional(readOnly = true)
    public List<FulfillmentAssignmentResponse> queueForWarehouse(Long warehouseId) {
        return assignmentRepository.findByWarehouseIdAndStatusNotOrderByCreatedAt(warehouseId, FulfillmentStatus.DELIVERED).stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public FulfillmentAssignmentResponse pack(Long warehouseId, Long assignmentId, String actorEmail) {
        return transition(warehouseId, assignmentId, FulfillmentStatus.PACKED, OrderStatus.PACKED, actorEmail);
    }

    @Override
    @Transactional
    public FulfillmentAssignmentResponse ship(Long warehouseId, Long assignmentId, String actorEmail) {
        return transition(warehouseId, assignmentId, FulfillmentStatus.SHIPPED, OrderStatus.SHIPPED, actorEmail);
    }

    @Override
    @Transactional
    public FulfillmentAssignmentResponse deliver(Long warehouseId, Long assignmentId, String actorEmail) {
        return transition(warehouseId, assignmentId, FulfillmentStatus.DELIVERED, OrderStatus.DELIVERED, actorEmail);
    }

    private FulfillmentAssignmentResponse transition(Long warehouseId, Long assignmentId, FulfillmentStatus target,
                                                       OrderStatus orderTarget, String actorEmail) {
        Long orderId = assignmentRepository.findOrderIdById(assignmentId)
                .orElseThrow(() -> NotFoundException.of("FulfillmentAssignment", assignmentId));

        List<FulfillmentAssignment> siblings = assignmentRepository.findByOrderIdForUpdate(orderId);
        FulfillmentAssignment assignment = siblings.stream()
                .filter(a -> a.getId().equals(assignmentId) && a.getWarehouseId().equals(warehouseId))
                .findFirst()
                .orElseThrow(() -> NotFoundException.of("FulfillmentAssignment", assignmentId));

        if (!assignment.getStatus().canTransitionTo(target)) {
            throw new BusinessRuleException("Cannot transition fulfillment assignment from %s to %s"
                    .formatted(assignment.getStatus(), target));
        }
        assignment.setStatus(target);
        assignmentRepository.save(assignment);

        if (target == FulfillmentStatus.SHIPPED) {
            List<WarehouseAllocationLine> allocations = orderService.getWarehouseAllocations(orderId, warehouseId);
            List<InventoryAdjustmentLine> lines = allocations.stream()
                    .map(line -> new InventoryAdjustmentLine(line.productId(), warehouseId, line.quantity()))
                    .toList();
            inventoryService.deductOnShip(lines);
            shipmentRepository.save(Shipment.builder()
                    .fulfillmentAssignmentId(assignment.getId())
                    .trackingNumber(generateTrackingNumber())
                    .build());
        }

        boolean anyCancelled = siblings.stream().anyMatch(a -> a.getStatus() == FulfillmentStatus.CANCELLED);
        boolean allSiblingsReachedTarget = !anyCancelled && siblings.stream().allMatch(a -> a.getStatus().ordinal() >= target.ordinal());
        if (allSiblingsReachedTarget) {
            orderService.transition(orderId, orderTarget, actorEmail);
        }
        return toResponse(assignment);
    }

    @Override
    @Transactional
    public Set<Long> cancelAssignmentsForOrder(Long orderId) {
        List<FulfillmentAssignment> assignments = assignmentRepository.findByOrderIdForUpdate(orderId);
        Set<Long> notCancelledWarehouseIds = new HashSet<>();
        for (FulfillmentAssignment assignment : assignments) {
            if (assignment.getStatus().canTransitionTo(FulfillmentStatus.CANCELLED)) {
                assignment.setStatus(FulfillmentStatus.CANCELLED);
                assignmentRepository.save(assignment);
            } else {
                notCancelledWarehouseIds.add(assignment.getWarehouseId());
            }
        }
        return notCancelledWarehouseIds;
    }

    private String generateTrackingNumber() {
        return "TRK-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
    }

    private FulfillmentAssignmentResponse toResponse(FulfillmentAssignment assignment) {
        return new FulfillmentAssignmentResponse(assignment.getId(), assignment.getOrderId(), assignment.getWarehouseId(),
                assignment.getStatus(), assignment.getCreatedAt());
    }
}
