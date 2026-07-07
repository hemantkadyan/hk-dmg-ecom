package com.dmg.hkecom.pricing;

import com.dmg.hkecom.pricing.dto.DiscountRequest;
import com.dmg.hkecom.pricing.dto.DiscountResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.Optional;

public interface DiscountService {

    DiscountResponse create(DiscountRequest request);

    DiscountResponse update(Long id, DiscountRequest request);

    void delete(Long id);

    DiscountResponse get(Long id);

    Page<DiscountResponse> list(Pageable pageable);

    Optional<AppliedDiscount> resolveBestDiscount(Long productId, Long categoryId, BigDecimal unitPrice);
}
