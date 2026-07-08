package com.dmg.hkecom.catalog;

import com.dmg.hkecom.catalog.dto.ProductRequest;
import com.dmg.hkecom.catalog.dto.ProductResponse;
import com.dmg.hkecom.common.cache.CacheConfig;
import com.dmg.hkecom.common.exception.BadRequestException;
import com.dmg.hkecom.common.exception.ConflictException;
import com.dmg.hkecom.common.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
class ProductServiceImpl implements ProductService {

    private static final Set<String> ALLOWED_SORT_PROPERTIES = Set.of("id", "name", "price", "createdAt");

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final CategoryService categoryService;

    @Override
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheConfig.PRODUCT_BY_ID, allEntries = true),
            @CacheEvict(value = CacheConfig.PRODUCT_SEARCH, allEntries = true)
    })
    public ProductResponse create(ProductRequest request) {
        if (!categoryRepository.existsById(request.categoryId())) {
            throw NotFoundException.of("Category", request.categoryId());
        }
        if (productRepository.existsBySkuIgnoreCase(request.sku())) {
            throw new ConflictException("A product with SKU '%s' already exists".formatted(request.sku()));
        }
        Product product = Product.builder()
                .sku(request.sku())
                .name(request.name())
                .description(request.description())
                .price(request.price())
                .category(categoryRepository.getReferenceById(request.categoryId()))
                .active(true)
                .build();
        saveOrTranslateConflict(product, request.sku());
        return toResponse(product);
    }

    @Override
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheConfig.PRODUCT_BY_ID, allEntries = true),
            @CacheEvict(value = CacheConfig.PRODUCT_SEARCH, allEntries = true)
    })
    public ProductResponse update(Long id, ProductRequest request) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> NotFoundException.of("Product", id));
        if (!categoryRepository.existsById(request.categoryId())) {
            throw NotFoundException.of("Category", request.categoryId());
        }
        if (productRepository.existsBySkuIgnoreCaseAndIdNot(request.sku(), id)) {
            throw new ConflictException("A product with SKU '%s' already exists".formatted(request.sku()));
        }
        product.setSku(request.sku());
        product.setName(request.name());
        product.setDescription(request.description());
        product.setPrice(request.price());
        product.setCategory(categoryRepository.getReferenceById(request.categoryId()));
        saveOrTranslateConflict(product, request.sku());
        return toResponse(product);
    }

    @Override
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheConfig.PRODUCT_BY_ID, allEntries = true),
            @CacheEvict(value = CacheConfig.PRODUCT_SEARCH, allEntries = true)
    })
    public void delete(Long id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> NotFoundException.of("Product", id));
        product.setActive(false);
        productRepository.save(product);
    }

    @Override
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheConfig.PRODUCT_BY_ID, allEntries = true),
            @CacheEvict(value = CacheConfig.PRODUCT_SEARCH, allEntries = true)
    })
    public void activate(Long id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> NotFoundException.of("Product", id));
        product.setActive(true);
        productRepository.save(product);
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = CacheConfig.PRODUCT_BY_ID, key = "#id")
    public ProductResponse get(Long id) {
        return productRepository.findById(id)
                .map(this::toResponse)
                .orElseThrow(() -> NotFoundException.of("Product", id));
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(CacheConfig.PRODUCT_SEARCH)
    public Page<ProductResponse> search(String name, Long categoryId, BigDecimal minPrice, BigDecimal maxPrice, Pageable pageable) {
        assertValidSort(pageable);
        List<Long> categoryIds = categoryId != null ? categoryService.categoryAndDescendantIds(categoryId) : null;
        Specification<Product> spec = Specification.where(ProductSpecifications.isActive(true))
                .and(ProductSpecifications.nameContains(name))
                .and(ProductSpecifications.inCategoryIds(categoryIds))
                .and(ProductSpecifications.priceGreaterThanOrEqual(minPrice))
                .and(ProductSpecifications.priceLessThanOrEqual(maxPrice));
        return productRepository.findAll(spec, pageable).map(this::toResponse);
    }

    private void assertValidSort(Pageable pageable) {
        for (Sort.Order order : pageable.getSort()) {
            if (!ALLOWED_SORT_PROPERTIES.contains(order.getProperty())) {
                throw new BadRequestException("Unsupported sort property: " + order.getProperty());
            }
        }
    }

    private void saveOrTranslateConflict(Product product, String sku) {
        try {
            productRepository.save(product);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("A product with SKU '%s' already exists".formatted(sku));
        }
    }

    private ProductResponse toResponse(Product product) {
        return new ProductResponse(
                product.getId(),
                product.getSku(),
                product.getName(),
                product.getDescription(),
                product.getPrice(),
                product.getCategory().getId(),
                product.isActive()
        );
    }
}
