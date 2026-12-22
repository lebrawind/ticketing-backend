package com.khalouda.hotelhub.controller;

import com.khalouda.hotelhub.model.dto.RefundRequest;
import com.khalouda.hotelhub.model.dto.RefundResponse;
import com.khalouda.hotelhub.model.entity.User;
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

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class RefundController {

    private final RefundService refundService;

    @PostMapping("/bookings/{bookingId}/refund")
    public RefundResponse refund(@PathVariable Long bookingId,
                                 @RequestHeader("Idempotency-Key") String idempotencyKey,
                                 @RequestBody(required = false) RefundRequest request) {
        User user = UtilityService.getCurrentUser();
        return refundService.create(user.getId(), bookingId, idempotencyKey, request);
    }

    @GetMapping("/refunds/{id}")
    public RefundResponse get(@PathVariable Long id) {
        return refundService.get(id);
    }
}
