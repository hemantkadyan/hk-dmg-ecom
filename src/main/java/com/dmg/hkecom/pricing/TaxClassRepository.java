package com.dmg.hkecom.pricing;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TaxClassRepository extends JpaRepository<TaxClass, Long> {

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);
}
