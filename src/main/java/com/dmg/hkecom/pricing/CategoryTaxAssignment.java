package com.dmg.hkecom.pricing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "category_tax_assignments")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CategoryTaxAssignment {

    @Id
    @Column(name = "category_id")
    private Long categoryId;

    @Column(name = "tax_class_id", nullable = false)
    private Long taxClassId;
}
