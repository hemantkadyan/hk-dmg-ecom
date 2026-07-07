package com.dmg.hkecom.pricing;

import com.dmg.hkecom.pricing.dto.AssignCategoryTaxRequest;
import com.dmg.hkecom.pricing.dto.TaxClassRequest;
import com.dmg.hkecom.pricing.dto.TaxClassResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/tax-classes")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class TaxClassController {

    private final TaxService taxService;

    @GetMapping
    public Page<TaxClassResponse> list(Pageable pageable) {
        return taxService.listTaxClasses(pageable);
    }

    @GetMapping("/{id}")
    public TaxClassResponse get(@PathVariable Long id) {
        return taxService.getTaxClass(id);
    }

    @PostMapping
    public ResponseEntity<TaxClassResponse> create(@Valid @RequestBody TaxClassRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(taxService.createTaxClass(request));
    }

    @PutMapping("/{id}")
    public TaxClassResponse update(@PathVariable Long id, @Valid @RequestBody TaxClassRequest request) {
        return taxService.updateTaxClass(id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        taxService.deleteTaxClass(id);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/categories/{categoryId}/assignment")
    public ResponseEntity<Void> assign(@PathVariable Long categoryId, @Valid @RequestBody AssignCategoryTaxRequest request) {
        taxService.assignCategoryTax(categoryId, request.taxClassId());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/categories/{categoryId}/assignment")
    public ResponseEntity<Void> unassign(@PathVariable Long categoryId) {
        taxService.unassignCategoryTax(categoryId);
        return ResponseEntity.noContent().build();
    }
}
