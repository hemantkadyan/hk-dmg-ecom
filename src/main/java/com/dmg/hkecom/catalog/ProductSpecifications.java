package com.dmg.hkecom.catalog;

import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.util.List;

final class ProductSpecifications {

    private ProductSpecifications() {
    }

    static Specification<Product> nameContains(String name) {
        return (root, query, cb) -> name == null
                ? null
                : cb.like(cb.lower(root.get("name")), "%" + name.toLowerCase() + "%");
    }

    static Specification<Product> inCategoryIds(List<Long> categoryIds) {
        return (root, query, cb) -> categoryIds == null
                ? null
                : root.get("category").get("id").in(categoryIds);
    }

    static Specification<Product> priceGreaterThanOrEqual(BigDecimal min) {
        return (root, query, cb) -> min == null
                ? null
                : cb.greaterThanOrEqualTo(root.get("price"), min);
    }

    static Specification<Product> priceLessThanOrEqual(BigDecimal max) {
        return (root, query, cb) -> max == null
                ? null
                : cb.lessThanOrEqualTo(root.get("price"), max);
    }

    static Specification<Product> isActive(boolean active) {
        return (root, query, cb) -> cb.equal(root.get("active"), active);
    }
}
