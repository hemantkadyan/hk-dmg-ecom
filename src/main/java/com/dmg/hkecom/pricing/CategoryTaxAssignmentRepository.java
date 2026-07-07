package com.dmg.hkecom.pricing;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CategoryTaxAssignmentRepository extends JpaRepository<CategoryTaxAssignment, Long> {

    boolean existsByTaxClassId(Long taxClassId);
}
