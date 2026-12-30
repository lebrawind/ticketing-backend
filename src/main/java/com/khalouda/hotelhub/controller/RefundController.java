package com.khalouda.hotelhub.controller;

import com.khalouda.hotelhub.model.dto.RefundRequest;
import com.khalouda.hotelhub.model.dto.RefundResponse;
import com.khalouda.hotelhub.service.RefundService;
import com.khalouda.hotelhub.service.UtilityService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.khalouda.hotelhub.service.BookingService;
import com.khalouda.hotelhub.security.Caller;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class RefundController {

    private final RefundService refundService;
    private final BookingService bookingService;

    @PostMapping("/bookings/{bookingId}/refund")
    public RefundResponse refund(@PathVariable Long bookingId,
                                 @RequestHeader("Idempotency-Key") String idempotencyKey,
                                 @RequestBody(required = false) RefundRequest request) {
        return refundService.create(Caller.current().actingUserId(), bookingId, idempotencyKey, request);
    }

    @GetMapping("/refunds/{id}")
    public RefundResponse get(@PathVariable Long id) {
        Long bookingId = refundService.require(id).getBookingId();
        Caller.current().requireAccess(bookingService.require(bookingId).getUserId());
        return refundService.get(id);
    }
}
