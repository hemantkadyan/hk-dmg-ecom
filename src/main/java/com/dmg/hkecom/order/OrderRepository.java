package com.dmg.hkecom.order;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {

    @Query("select distinct o from Order o left join fetch o.items where o.idempotencyKey = :key")
    Optional<Order> findByIdempotencyKeyWithItems(@Param("key") String key);
}
