package com.dmg.hkecom.inventory;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Deliberately holds {@code productId}/{@code warehouseId} as plain foreign-key values
 * rather than JPA {@code @ManyToOne} references to Product/Warehouse — this keeps the
 * Inventory module decoupled from the Catalog/Warehouse entity classes at the ORM level
 * (referential integrity is still enforced by the DB-level FK constraints).
 *
 * <p>Deliberately has no {@code @Version} column: every mutation path already goes
 * through a {@code PESSIMISTIC_WRITE} row lock, and combining that with optimistic
 * versioning causes Hibernate to raise a spurious {@code ObjectOptimisticLockingFailureException}
 * when the version-increment-on-lock-acquisition races a genuinely serialized concurrent
 * writer — proven by a real concurrency test before this fix.
 */
@Entity
@Table(name = "inventory_items")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InventoryItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;

    @Column(name = "on_hand", nullable = false)
    @Builder.Default
    private int onHand = 0;

    @Column(nullable = false)
    @Builder.Default
    private int reserved = 0;

    @Column(name = "low_stock_threshold", nullable = false)
    @Builder.Default
    private int lowStockThreshold = 0;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();
}
