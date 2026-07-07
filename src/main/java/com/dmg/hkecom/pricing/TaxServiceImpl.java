package com.dmg.hkecom.pricing;

import com.dmg.hkecom.catalog.CategoryService;
import com.dmg.hkecom.common.exception.ConflictException;
import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.pricing.dto.TaxClassRequest;
import com.dmg.hkecom.pricing.dto.TaxClassResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Service
class TaxServiceImpl implements TaxService {

    private final TaxClassRepository taxClassRepository;
    private final CategoryTaxAssignmentRepository categoryTaxAssignmentRepository;
    private final CategoryService categoryService;
    private final BigDecimal defaultTaxRate;

    TaxServiceImpl(TaxClassRepository taxClassRepository,
                   CategoryTaxAssignmentRepository categoryTaxAssignmentRepository,
                   CategoryService categoryService,
                   @Value("${app.tax.default-rate}") BigDecimal defaultTaxRate) {
        this.taxClassRepository = taxClassRepository;
        this.categoryTaxAssignmentRepository = categoryTaxAssignmentRepository;
        this.categoryService = categoryService;
        this.defaultTaxRate = defaultTaxRate;
    }

    @Override
    @Transactional
    public TaxClassResponse createTaxClass(TaxClassRequest request) {
        if (taxClassRepository.existsByNameIgnoreCase(request.name())) {
            throw new ConflictException("A tax class named '%s' already exists".formatted(request.name()));
        }
        TaxClass taxClass = TaxClass.builder().name(request.name()).rate(request.rate()).build();
        saveOrTranslateConflict(taxClass, request.name());
        return toResponse(taxClass);
    }

    @Override
    @Transactional
    public TaxClassResponse updateTaxClass(Long id, TaxClassRequest request) {
        TaxClass taxClass = taxClassRepository.findById(id)
                .orElseThrow(() -> NotFoundException.of("TaxClass", id));
        if (taxClassRepository.existsByNameIgnoreCaseAndIdNot(request.name(), id)) {
            throw new ConflictException("A tax class named '%s' already exists".formatted(request.name()));
        }
        taxClass.setName(request.name());
        taxClass.setRate(request.rate());
        saveOrTranslateConflict(taxClass, request.name());
        return toResponse(taxClass);
    }

    @Override
    @Transactional
    public void deleteTaxClass(Long id) {
        if (!taxClassRepository.existsById(id)) {
            throw NotFoundException.of("TaxClass", id);
        }
        if (categoryTaxAssignmentRepository.existsByTaxClassId(id)) {
            throw new ConflictException("Tax class is assigned to one or more categories and cannot be deleted");
        }
        taxClassRepository.deleteById(id);
    }

    @Override
    @Transactional(readOnly = true)
    public TaxClassResponse getTaxClass(Long id) {
        return taxClassRepository.findById(id)
                .map(this::toResponse)
                .orElseThrow(() -> NotFoundException.of("TaxClass", id));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<TaxClassResponse> listTaxClasses(Pageable pageable) {
        return taxClassRepository.findAll(pageable).map(this::toResponse);
    }

    @Override
    @Transactional
    public void assignCategoryTax(Long categoryId, Long taxClassId) {
        categoryService.get(categoryId);
        if (!taxClassRepository.existsById(taxClassId)) {
            throw NotFoundException.of("TaxClass", taxClassId);
        }
        CategoryTaxAssignment assignment = categoryTaxAssignmentRepository.findById(categoryId)
                .orElseGet(() -> CategoryTaxAssignment.builder().categoryId(categoryId).build());
        assignment.setTaxClassId(taxClassId);
        categoryTaxAssignmentRepository.save(assignment);
    }

    @Override
    @Transactional
    public void unassignCategoryTax(Long categoryId) {
        categoryService.get(categoryId);
        categoryTaxAssignmentRepository.deleteById(categoryId);
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal calculateTax(Long categoryId, BigDecimal taxableAmount) {
        categoryService.get(categoryId);
        BigDecimal rate = categoryTaxAssignmentRepository.findById(categoryId)
                .map(CategoryTaxAssignment::getTaxClassId)
                .flatMap(taxClassRepository::findById)
                .map(TaxClass::getRate)
                .orElse(defaultTaxRate);
        return taxableAmount.multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }

    private void saveOrTranslateConflict(TaxClass taxClass, String name) {
        try {
            taxClassRepository.save(taxClass);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("A tax class named '%s' already exists".formatted(name));
        }
    }

    private TaxClassResponse toResponse(TaxClass taxClass) {
        return new TaxClassResponse(taxClass.getId(), taxClass.getName(), taxClass.getRate());
    }
}
