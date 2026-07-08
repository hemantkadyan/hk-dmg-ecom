package com.dmg.hkecom.returns;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ReturnRequestRepository extends JpaRepository<ReturnRequest, Long> {

    List<ReturnRequest> findByOrderId(Long orderId);

    Page<ReturnRequest> findByCustomerId(Long customerId, Pageable pageable);
}
