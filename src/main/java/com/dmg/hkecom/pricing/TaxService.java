package com.dmg.hkecom.pricing;

import com.dmg.hkecom.pricing.dto.TaxClassRequest;
import com.dmg.hkecom.pricing.dto.TaxClassResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;

public interface TaxService {

    TaxClassResponse createTaxClass(TaxClassRequest request);

    TaxClassResponse updateTaxClass(Long id, TaxClassRequest request);

    void deleteTaxClass(Long id);

    TaxClassResponse getTaxClass(Long id);

    Page<TaxClassResponse> listTaxClasses(Pageable pageable);

    void assignCategoryTax(Long categoryId, Long taxClassId);

    void unassignCategoryTax(Long categoryId);

    BigDecimal calculateTax(Long categoryId, BigDecimal taxableAmount);
}
