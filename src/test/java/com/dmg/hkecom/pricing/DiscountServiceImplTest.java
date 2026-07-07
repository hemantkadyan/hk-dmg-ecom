package com.dmg.hkecom.pricing;

import com.dmg.hkecom.common.exception.BusinessRuleException;
import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.pricing.dto.DiscountRequest;
import com.dmg.hkecom.pricing.dto.DiscountResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DiscountServiceImplTest {

    @Mock
    private DiscountRepository discountRepository;

    private DiscountServiceImpl discountService;

    private final Instant past = Instant.now().minus(10, ChronoUnit.DAYS);
    private final Instant future = Instant.now().plus(10, ChronoUnit.DAYS);

    @BeforeEach
    void setUp() {
        discountService = new DiscountServiceImpl(discountRepository);
    }

    private Discount discount(Long id, DiscountType type, BigDecimal value, DiscountScope scope, Long scopeId, Instant starts, Instant ends) {
        return Discount.builder().id(id).name("D" + id).type(type).value(value).scope(scope).scopeId(scopeId)
                .startsAt(starts).endsAt(ends).active(true).build();
    }

    @Test
    void createsDiscount() {
        DiscountRequest request = new DiscountRequest("Summer Sale", DiscountType.PERCENTAGE, new BigDecimal("0.20"),
                DiscountScope.CATEGORY, 5L, past, future);

        DiscountResponse response = discountService.create(request);

        assertThat(response.name()).isEqualTo("Summer Sale");
        assertThat(response.value()).isEqualByComparingTo("0.20");
    }

    @Test
    void createRejectsEndsAtBeforeStartsAt() {
        DiscountRequest request = new DiscountRequest("Bad", DiscountType.PERCENTAGE, new BigDecimal("0.10"),
                DiscountScope.CATEGORY, 5L, future, past);

        assertThatThrownBy(() -> discountService.create(request))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void createRejectsPercentageOverOneHundredPercent() {
        DiscountRequest request = new DiscountRequest("Bad", DiscountType.PERCENTAGE, new BigDecimal("1.5"),
                DiscountScope.CATEGORY, 5L, past, future);

        assertThatThrownBy(() -> discountService.create(request))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void updatesDiscount() {
        Discount existing = discount(1L, DiscountType.FLAT, new BigDecimal("5.00"), DiscountScope.PRODUCT, 2L, past, future);
        when(discountRepository.findById(1L)).thenReturn(Optional.of(existing));
        DiscountRequest request = new DiscountRequest("Updated", DiscountType.FLAT, new BigDecimal("10.00"),
                DiscountScope.PRODUCT, 2L, past, future);

        DiscountResponse response = discountService.update(1L, request);

        assertThat(response.name()).isEqualTo("Updated");
        assertThat(response.value()).isEqualByComparingTo("10.00");
    }

    @Test
    void updateRejectsUnknownDiscount() {
        when(discountRepository.findById(99L)).thenReturn(Optional.empty());
        DiscountRequest request = new DiscountRequest("X", DiscountType.FLAT, BigDecimal.ONE,
                DiscountScope.PRODUCT, 1L, past, future);

        assertThatThrownBy(() -> discountService.update(99L, request))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void deletesDiscount() {
        when(discountRepository.existsById(1L)).thenReturn(true);

        discountService.delete(1L);

        verify(discountRepository).deleteById(1L);
    }

    @Test
    void deleteRejectsUnknownDiscount() {
        when(discountRepository.existsById(99L)).thenReturn(false);

        assertThatThrownBy(() -> discountService.delete(99L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void getReturnsDiscountResponse() {
        Discount existing = discount(1L, DiscountType.FLAT, BigDecimal.ONE, DiscountScope.PRODUCT, 2L, past, future);
        when(discountRepository.findById(1L)).thenReturn(Optional.of(existing));

        DiscountResponse response = discountService.get(1L);

        assertThat(response.id()).isEqualTo(1L);
    }

    @Test
    void getThrowsNotFoundForUnknownId() {
        when(discountRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> discountService.get(99L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void listMapsPageOfEntitiesToResponses() {
        Discount existing = discount(1L, DiscountType.FLAT, BigDecimal.ONE, DiscountScope.PRODUCT, 2L, past, future);
        Pageable pageable = PageRequest.of(0, 10);
        Page<Discount> page = new PageImpl<>(List.of(existing), pageable, 1);
        when(discountRepository.findAll(pageable)).thenReturn(page);

        Page<DiscountResponse> result = discountService.list(pageable);

        assertThat(result.getContent()).hasSize(1);
    }

    @Test
    void resolveBestDiscountReturnsEmptyWhenNoneApplicable() {
        when(discountRepository.findByScopeAndScopeIdAndActiveTrue(DiscountScope.PRODUCT, 1L)).thenReturn(List.of());
        when(discountRepository.findByScopeAndScopeIdAndActiveTrue(DiscountScope.CATEGORY, 2L)).thenReturn(List.of());

        Optional<AppliedDiscount> result = discountService.resolveBestDiscount(1L, 2L, new BigDecimal("100.00"));

        assertThat(result).isEmpty();
    }

    @Test
    void resolveBestDiscountAppliesCategoryInheritedDiscount() {
        Discount categoryDiscount = discount(1L, DiscountType.PERCENTAGE, new BigDecimal("0.10"), DiscountScope.CATEGORY, 2L, past, future);
        when(discountRepository.findByScopeAndScopeIdAndActiveTrue(DiscountScope.PRODUCT, 1L)).thenReturn(List.of());
        when(discountRepository.findByScopeAndScopeIdAndActiveTrue(DiscountScope.CATEGORY, 2L)).thenReturn(List.of(categoryDiscount));

        Optional<AppliedDiscount> result = discountService.resolveBestDiscount(1L, 2L, new BigDecimal("100.00"));

        assertThat(result).isPresent();
        assertThat(result.get().discountAmount()).isEqualByComparingTo("10.00");
    }

    @Test
    void resolveBestDiscountPicksLargerOfOverlappingProductAndCategoryDiscounts() {
        Discount productDiscount = discount(1L, DiscountType.FLAT, new BigDecimal("5.00"), DiscountScope.PRODUCT, 1L, past, future);
        Discount categoryDiscount = discount(2L, DiscountType.PERCENTAGE, new BigDecimal("0.20"), DiscountScope.CATEGORY, 2L, past, future);
        when(discountRepository.findByScopeAndScopeIdAndActiveTrue(DiscountScope.PRODUCT, 1L)).thenReturn(List.of(productDiscount));
        when(discountRepository.findByScopeAndScopeIdAndActiveTrue(DiscountScope.CATEGORY, 2L)).thenReturn(List.of(categoryDiscount));

        Optional<AppliedDiscount> result = discountService.resolveBestDiscount(1L, 2L, new BigDecimal("100.00"));

        assertThat(result).isPresent();
        assertThat(result.get().discountId()).isEqualTo(2L);
        assertThat(result.get().discountAmount()).isEqualByComparingTo("20.00");
    }

    @Test
    void resolveBestDiscountExcludesExpiredDiscount() {
        Discount expired = discount(1L, DiscountType.PERCENTAGE, new BigDecimal("0.50"), DiscountScope.PRODUCT, 1L,
                past.minus(20, ChronoUnit.DAYS), past);
        when(discountRepository.findByScopeAndScopeIdAndActiveTrue(DiscountScope.PRODUCT, 1L)).thenReturn(List.of(expired));
        when(discountRepository.findByScopeAndScopeIdAndActiveTrue(DiscountScope.CATEGORY, 2L)).thenReturn(List.of());

        Optional<AppliedDiscount> result = discountService.resolveBestDiscount(1L, 2L, new BigDecimal("100.00"));

        assertThat(result).isEmpty();
    }

    @Test
    void resolveBestDiscountExcludesNotYetStartedDiscount() {
        Discount notStarted = discount(1L, DiscountType.PERCENTAGE, new BigDecimal("0.50"), DiscountScope.PRODUCT, 1L,
                future, future.plus(20, ChronoUnit.DAYS));
        when(discountRepository.findByScopeAndScopeIdAndActiveTrue(DiscountScope.PRODUCT, 1L)).thenReturn(List.of(notStarted));
        when(discountRepository.findByScopeAndScopeIdAndActiveTrue(DiscountScope.CATEGORY, 2L)).thenReturn(List.of());

        Optional<AppliedDiscount> result = discountService.resolveBestDiscount(1L, 2L, new BigDecimal("100.00"));

        assertThat(result).isEmpty();
    }

    @Test
    void resolveBestDiscountClampsFlatDiscountAtUnitPrice() {
        Discount bigFlat = discount(1L, DiscountType.FLAT, new BigDecimal("500.00"), DiscountScope.PRODUCT, 1L, past, future);
        when(discountRepository.findByScopeAndScopeIdAndActiveTrue(DiscountScope.PRODUCT, 1L)).thenReturn(List.of(bigFlat));
        when(discountRepository.findByScopeAndScopeIdAndActiveTrue(DiscountScope.CATEGORY, 2L)).thenReturn(List.of());

        Optional<AppliedDiscount> result = discountService.resolveBestDiscount(1L, 2L, new BigDecimal("50.00"));

        assertThat(result).isPresent();
        assertThat(result.get().discountAmount()).isEqualByComparingTo("50.00");
    }
}
