package com.dmg.hkecom.pricing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DiscountRepository extends JpaRepository<Discount, Long> {

    List<Discount> findByScopeAndScopeIdAndActiveTrue(DiscountScope scope, Long scopeId);
}
