package com.dmg.hkecom.pricing;

import com.dmg.hkecom.catalog.CategoryService;
import com.dmg.hkecom.catalog.dto.CategoryResponse;
import com.dmg.hkecom.common.exception.ConflictException;
import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.pricing.dto.TaxClassRequest;
import com.dmg.hkecom.pricing.dto.TaxClassResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaxServiceImplTest {

    @Mock
    private TaxClassRepository taxClassRepository;
    @Mock
    private CategoryTaxAssignmentRepository categoryTaxAssignmentRepository;
    @Mock
    private CategoryService categoryService;

    private TaxServiceImpl taxService;

    @BeforeEach
    void setUp() {
        taxService = new TaxServiceImpl(taxClassRepository, categoryTaxAssignmentRepository, categoryService, new BigDecimal("0.18"));
    }

    @Test
    void createsTaxClass() {
        when(taxClassRepository.existsByNameIgnoreCase("Standard")).thenReturn(false);

        TaxClassResponse response = taxService.createTaxClass(new TaxClassRequest("Standard", new BigDecimal("0.18")));

        assertThat(response.name()).isEqualTo("Standard");
        assertThat(response.rate()).isEqualByComparingTo("0.18");
    }

    @Test
    void createRejectsDuplicateName() {
        when(taxClassRepository.existsByNameIgnoreCase("Standard")).thenReturn(true);

        assertThatThrownBy(() -> taxService.createTaxClass(new TaxClassRequest("Standard", BigDecimal.ZERO)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void createTranslatesConcurrentDuplicateSaveIntoConflict() {
        when(taxClassRepository.existsByNameIgnoreCase("Standard")).thenReturn(false);
        when(taxClassRepository.save(any())).thenThrow(new DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> taxService.createTaxClass(new TaxClassRequest("Standard", BigDecimal.ZERO)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void updatesTaxClass() {
        TaxClass existing = TaxClass.builder().id(1L).name("Standard").rate(new BigDecimal("0.10")).build();
        when(taxClassRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(taxClassRepository.existsByNameIgnoreCaseAndIdNot("Reduced", 1L)).thenReturn(false);

        TaxClassResponse response = taxService.updateTaxClass(1L, new TaxClassRequest("Reduced", new BigDecimal("0.05")));

        assertThat(response.name()).isEqualTo("Reduced");
        assertThat(response.rate()).isEqualByComparingTo("0.05");
    }

    @Test
    void updateRejectsUnknownTaxClass() {
        when(taxClassRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> taxService.updateTaxClass(99L, new TaxClassRequest("X", BigDecimal.ZERO)))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void updateRejectsDuplicateNameExcludingSelf() {
        TaxClass existing = TaxClass.builder().id(1L).name("Standard").rate(BigDecimal.ZERO).build();
        when(taxClassRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(taxClassRepository.existsByNameIgnoreCaseAndIdNot("Reduced", 1L)).thenReturn(true);

        assertThatThrownBy(() -> taxService.updateTaxClass(1L, new TaxClassRequest("Reduced", BigDecimal.ZERO)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void deletesTaxClass() {
        when(taxClassRepository.existsById(1L)).thenReturn(true);
        when(categoryTaxAssignmentRepository.existsByTaxClassId(1L)).thenReturn(false);

        taxService.deleteTaxClass(1L);

        verify(taxClassRepository).deleteById(1L);
    }

    @Test
    void deleteRejectsUnknownTaxClass() {
        when(taxClassRepository.existsById(99L)).thenReturn(false);

        assertThatThrownBy(() -> taxService.deleteTaxClass(99L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void deleteRejectsTaxClassInUse() {
        when(taxClassRepository.existsById(1L)).thenReturn(true);
        when(categoryTaxAssignmentRepository.existsByTaxClassId(1L)).thenReturn(true);

        assertThatThrownBy(() -> taxService.deleteTaxClass(1L))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void getReturnsTaxClassResponse() {
        TaxClass existing = TaxClass.builder().id(1L).name("Standard").rate(new BigDecimal("0.18")).build();
        when(taxClassRepository.findById(1L)).thenReturn(Optional.of(existing));

        TaxClassResponse response = taxService.getTaxClass(1L);

        assertThat(response.name()).isEqualTo("Standard");
    }

    @Test
    void getThrowsNotFoundForUnknownId() {
        when(taxClassRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> taxService.getTaxClass(99L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void listMapsPageOfEntitiesToResponses() {
        TaxClass existing = TaxClass.builder().id(1L).name("Standard").rate(BigDecimal.ZERO).build();
        Pageable pageable = PageRequest.of(0, 10);
        Page<TaxClass> page = new PageImpl<>(List.of(existing), pageable, 1);
        when(taxClassRepository.findAll(pageable)).thenReturn(page);

        Page<TaxClassResponse> result = taxService.listTaxClasses(pageable);

        assertThat(result.getContent()).hasSize(1);
    }

    @Test
    void assignCategoryTaxCreatesNewAssignment() {
        when(categoryService.get(1L)).thenReturn(new CategoryResponse(1L, "Electronics", null));
        when(taxClassRepository.existsById(2L)).thenReturn(true);
        when(categoryTaxAssignmentRepository.findById(1L)).thenReturn(Optional.empty());

        taxService.assignCategoryTax(1L, 2L);

        verify(categoryTaxAssignmentRepository).save(any());
    }

    @Test
    void assignCategoryTaxUpdatesExistingAssignment() {
        when(categoryService.get(1L)).thenReturn(new CategoryResponse(1L, "Electronics", null));
        when(taxClassRepository.existsById(3L)).thenReturn(true);
        CategoryTaxAssignment existing = CategoryTaxAssignment.builder().categoryId(1L).taxClassId(2L).build();
        when(categoryTaxAssignmentRepository.findById(1L)).thenReturn(Optional.of(existing));

        taxService.assignCategoryTax(1L, 3L);

        assertThat(existing.getTaxClassId()).isEqualTo(3L);
    }

    @Test
    void assignCategoryTaxRejectsUnknownTaxClass() {
        when(categoryService.get(1L)).thenReturn(new CategoryResponse(1L, "Electronics", null));
        when(taxClassRepository.existsById(99L)).thenReturn(false);

        assertThatThrownBy(() -> taxService.assignCategoryTax(1L, 99L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void unassignCategoryTaxValidatesCategoryAndDeletes() {
        when(categoryService.get(1L)).thenReturn(new CategoryResponse(1L, "Electronics", null));

        taxService.unassignCategoryTax(1L);

        verify(categoryTaxAssignmentRepository).deleteById(1L);
    }

    @Test
    void calculateTaxUsesAssignedTaxClassRate() {
        when(categoryService.get(1L)).thenReturn(new CategoryResponse(1L, "Electronics", null));
        CategoryTaxAssignment assignment = CategoryTaxAssignment.builder().categoryId(1L).taxClassId(2L).build();
        when(categoryTaxAssignmentRepository.findById(1L)).thenReturn(Optional.of(assignment));
        when(taxClassRepository.findById(2L)).thenReturn(Optional.of(TaxClass.builder().id(2L).name("Reduced").rate(new BigDecimal("0.05")).build()));

        BigDecimal tax = taxService.calculateTax(1L, new BigDecimal("100.00"));

        assertThat(tax).isEqualByComparingTo("5.00");
    }

    @Test
    void calculateTaxFallsBackToDefaultRateWhenNoAssignment() {
        when(categoryService.get(1L)).thenReturn(new CategoryResponse(1L, "Electronics", null));
        when(categoryTaxAssignmentRepository.findById(1L)).thenReturn(Optional.empty());

        BigDecimal tax = taxService.calculateTax(1L, new BigDecimal("100.00"));

        assertThat(tax).isEqualByComparingTo("18.00");
    }

    @Test
    void calculateTaxHandlesZeroRate() {
        when(categoryService.get(1L)).thenReturn(new CategoryResponse(1L, "Electronics", null));
        CategoryTaxAssignment assignment = CategoryTaxAssignment.builder().categoryId(1L).taxClassId(2L).build();
        when(categoryTaxAssignmentRepository.findById(1L)).thenReturn(Optional.of(assignment));
        when(taxClassRepository.findById(2L)).thenReturn(Optional.of(TaxClass.builder().id(2L).name("Zero").rate(BigDecimal.ZERO).build()));

        BigDecimal tax = taxService.calculateTax(1L, new BigDecimal("100.00"));

        assertThat(tax).isEqualByComparingTo("0.00");
    }

    @Test
    void calculateTaxRoundsHalfUpToTwoDecimalPlaces() {
        when(categoryService.get(1L)).thenReturn(new CategoryResponse(1L, "Electronics", null));
        when(categoryTaxAssignmentRepository.findById(1L)).thenReturn(Optional.empty());

        BigDecimal tax = taxService.calculateTax(1L, new BigDecimal("10.005"));

        assertThat(tax).isEqualByComparingTo(new BigDecimal("10.005").multiply(new BigDecimal("0.18")).setScale(2, java.math.RoundingMode.HALF_UP));
    }
}
