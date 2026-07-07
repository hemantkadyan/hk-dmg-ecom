package com.dmg.hkecom.catalog;

import com.dmg.hkecom.catalog.dto.ProductRequest;
import com.dmg.hkecom.catalog.dto.ProductResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;

public interface ProductService {

    ProductResponse create(ProductRequest request);

    ProductResponse update(Long id, ProductRequest request);

    void delete(Long id);

    void activate(Long id);

    ProductResponse get(Long id);

    Page<ProductResponse> search(String name, Long categoryId, BigDecimal minPrice, BigDecimal maxPrice, Pageable pageable);
}
