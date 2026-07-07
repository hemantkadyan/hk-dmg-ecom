package com.dmg.hkecom.pricing;

import com.dmg.hkecom.common.exception.BusinessRuleException;
import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.pricing.dto.DiscountRequest;
import com.dmg.hkecom.pricing.dto.DiscountResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
class DiscountServiceImpl implements DiscountService {

    private final DiscountRepository discountRepository;

    @Override
    @Transactional
    public DiscountResponse create(DiscountRequest request) {
        validate(request);
        Discount discount = Discount.builder()
                .name(request.name())
                .type(request.type())
                .value(request.value())
                .scope(request.scope())
                .scopeId(request.scopeId())
                .startsAt(request.startsAt())
                .endsAt(request.endsAt())
                .active(true)
                .build();
        discountRepository.save(discount);
        return toResponse(discount);
    }

    @Override
    @Transactional
    public DiscountResponse update(Long id, DiscountRequest request) {
        validate(request);
        Discount discount = discountRepository.findById(id)
                .orElseThrow(() -> NotFoundException.of("Discount", id));
        discount.setName(request.name());
        discount.setType(request.type());
        discount.setValue(request.value());
        discount.setScope(request.scope());
        discount.setScopeId(request.scopeId());
        discount.setStartsAt(request.startsAt());
        discount.setEndsAt(request.endsAt());
        discountRepository.save(discount);
        return toResponse(discount);
    }

    @Override
    @Transactional
    public void delete(Long id) {
        if (!discountRepository.existsById(id)) {
            throw NotFoundException.of("Discount", id);
        }
        discountRepository.deleteById(id);
    }

    @Override
    @Transactional(readOnly = true)
    public DiscountResponse get(Long id) {
        return discountRepository.findById(id)
                .map(this::toResponse)
                .orElseThrow(() -> NotFoundException.of("Discount", id));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<DiscountResponse> list(Pageable pageable) {
        return discountRepository.findAll(pageable).map(this::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AppliedDiscount> resolveBestDiscount(Long productId, Long categoryId, BigDecimal unitPrice) {
        Instant now = Instant.now();
        List<Discount> candidates = new ArrayList<>();
        candidates.addAll(discountRepository.findByScopeAndScopeIdAndActiveTrue(DiscountScope.PRODUCT, productId));
        candidates.addAll(discountRepository.findByScopeAndScopeIdAndActiveTrue(DiscountScope.CATEGORY, categoryId));

        return candidates.stream()
                .filter(d -> !now.isBefore(d.getStartsAt()) && now.isBefore(d.getEndsAt()))
                .map(d -> toApplied(d, unitPrice))
                .max(Comparator.comparing(AppliedDiscount::discountAmount));
    }

    private void validate(DiscountRequest request) {
        if (!request.endsAt().isAfter(request.startsAt())) {
            throw new BusinessRuleException("endsAt must be after startsAt");
        }
        if (request.type() == DiscountType.PERCENTAGE && request.value().compareTo(BigDecimal.ONE) > 0) {
            throw new BusinessRuleException("Percentage discount value cannot exceed 1.0 (100%)");
        }
    }

    private AppliedDiscount toApplied(Discount discount, BigDecimal unitPrice) {
        BigDecimal amount = switch (discount.getType()) {
            case PERCENTAGE -> unitPrice.multiply(discount.getValue()).setScale(2, RoundingMode.HALF_UP);
            case FLAT -> discount.getValue().min(unitPrice).setScale(2, RoundingMode.HALF_UP);
        };
        return new AppliedDiscount(discount.getId(), discount.getName(), discount.getType(), discount.getValue(), amount);
    }

    private DiscountResponse toResponse(Discount discount) {
        return new DiscountResponse(discount.getId(), discount.getName(), discount.getType(), discount.getValue(),
                discount.getScope(), discount.getScopeId(), discount.getStartsAt(), discount.getEndsAt(), discount.isActive());
    }
}
