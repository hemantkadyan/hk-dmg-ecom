package com.dmg.hkecom.returns;

import com.dmg.hkecom.returns.dto.CreateReturnRequest;
import com.dmg.hkecom.returns.dto.ReturnRequestResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface ReturnService {

    ReturnRequestResponse request(Long orderId, CreateReturnRequest request);

    ReturnRequestResponse approve(Long returnId, String actorEmail);

    ReturnRequestResponse reject(Long returnId, String actorEmail);

    ReturnRequestResponse receive(Long returnId, String actorEmail);

    ReturnRequestResponse refund(Long returnId, String actorEmail);

    ReturnRequestResponse get(Long returnId);

    List<ReturnRequestResponse> listForOrder(Long orderId);

    Page<ReturnRequestResponse> listForCustomer(Long customerId, Pageable pageable);

    Page<ReturnRequestResponse> listAll(Pageable pageable);
}
