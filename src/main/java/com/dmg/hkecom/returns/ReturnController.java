package com.dmg.hkecom.returns;

import com.dmg.hkecom.returns.dto.CreateReturnRequest;
import com.dmg.hkecom.returns.dto.ReturnRequestResponse;
import com.dmg.hkecom.user.User;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class ReturnController {

    private final ReturnService returnService;

    @PostMapping("/api/v1/orders/{orderId}/returns")
    @PreAuthorize("hasRole('ADMIN') or @orderAccessGuard.isOwner(authentication, #orderId)")
    public ResponseEntity<ReturnRequestResponse> request(@PathVariable Long orderId, @Valid @RequestBody CreateReturnRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(returnService.request(orderId, request));
    }

    @GetMapping("/api/v1/orders/{orderId}/returns")
    @PreAuthorize("hasRole('ADMIN') or @orderAccessGuard.isOwner(authentication, #orderId)")
    public List<ReturnRequestResponse> listForOrder(@PathVariable Long orderId) {
        return returnService.listForOrder(orderId);
    }

    @GetMapping("/api/v1/returns/{id}")
    @PreAuthorize("hasRole('ADMIN') or @returnAccessGuard.isOwner(authentication, #id)")
    public ReturnRequestResponse get(@PathVariable Long id) {
        return returnService.get(id);
    }

    @GetMapping("/api/v1/returns")
    @PreAuthorize("hasRole('CUSTOMER')")
    public Page<ReturnRequestResponse> listMine(@AuthenticationPrincipal User user, Pageable pageable) {
        return returnService.listForCustomer(user.getId(), pageable);
    }

    @GetMapping("/api/v1/returns/admin")
    @PreAuthorize("hasRole('ADMIN')")
    public Page<ReturnRequestResponse> listAll(Pageable pageable) {
        return returnService.listAll(pageable);
    }

    @PostMapping("/api/v1/returns/{id}/approve")
    @PreAuthorize("hasRole('ADMIN')")
    public ReturnRequestResponse approve(@PathVariable Long id, @AuthenticationPrincipal User user) {
        return returnService.approve(id, user.getEmail());
    }

    @PostMapping("/api/v1/returns/{id}/reject")
    @PreAuthorize("hasRole('ADMIN')")
    public ReturnRequestResponse reject(@PathVariable Long id, @AuthenticationPrincipal User user) {
        return returnService.reject(id, user.getEmail());
    }

    @PostMapping("/api/v1/returns/{id}/receive")
    @PreAuthorize("hasRole('ADMIN')")
    public ReturnRequestResponse receive(@PathVariable Long id, @AuthenticationPrincipal User user) {
        return returnService.receive(id, user.getEmail());
    }

    @PostMapping("/api/v1/returns/{id}/refund")
    @PreAuthorize("hasRole('ADMIN')")
    public ReturnRequestResponse refund(@PathVariable Long id, @AuthenticationPrincipal User user) {
        return returnService.refund(id, user.getEmail());
    }
}
