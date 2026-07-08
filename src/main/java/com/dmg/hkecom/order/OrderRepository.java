package com.dmg.hkecom.order;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {

    @Query("select distinct o from Order o left join fetch o.items where o.idempotencyKey = :key")
    Optional<Order> findByIdempotencyKeyWithItems(@Param("key") String key);

    @Query("select o from Order o where o.customerId = :customerId and (:status is null or o.status = :status)")
    Page<Order> findByCustomerId(@Param("customerId") Long customerId, @Param("status") OrderStatus status, Pageable pageable);

    @Query("select o from Order o where (:status is null or o.status = :status)")
    Page<Order> findAllByOptionalStatus(@Param("status") OrderStatus status, Pageable pageable);
}
