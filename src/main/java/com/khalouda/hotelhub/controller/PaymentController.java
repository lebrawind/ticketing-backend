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

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;

    @PostMapping("/payments/notify")
    public PaymentResponse notify(@RequestBody PaymentNotifyRequest request) {
        return paymentService.pay(request.bookingId(), request.channel(), request.transactionNo());
    }

    @GetMapping("/bookings/{bookingId}/payment")
    public PaymentResponse getByBooking(@PathVariable Long bookingId) {
        return paymentService.getByBooking(bookingId);
    }
}
