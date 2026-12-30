package com.khalouda.hotelhub.controller;

import com.khalouda.hotelhub.model.dto.PaymentNotifyRequest;
import com.khalouda.hotelhub.model.dto.PaymentResponse;
import com.khalouda.hotelhub.service.PaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.khalouda.hotelhub.service.BookingService;
import com.khalouda.hotelhub.security.Caller;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;
    private final BookingService bookingService;

    /**
     * Simulated payment callback. A real gateway would authenticate itself with a signature;
     * here the caller must at least be the booking's owner, an admin or a trusted service.
     */
    @PostMapping("/payments/notify")
    public PaymentResponse notify(@RequestBody PaymentNotifyRequest request) {
        if (request.bookingId() == null) {
            throw new IllegalArgumentException("bookingId is required");
        }
        Caller.current().requireAccess(bookingService.require(request.bookingId()).getUserId());
        return paymentService.pay(request.bookingId(), request.channel(), request.transactionNo());
    }

    @GetMapping("/bookings/{bookingId}/payment")
    public PaymentResponse getByBooking(@PathVariable Long bookingId) {
        Caller.current().requireAccess(bookingService.require(bookingId).getUserId());
        return paymentService.getByBooking(bookingId);
    }
}
