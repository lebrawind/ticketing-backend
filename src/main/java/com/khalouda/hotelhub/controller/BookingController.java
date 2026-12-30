package com.khalouda.hotelhub.controller;

import com.khalouda.hotelhub.model.dto.BookingRequest;
import com.khalouda.hotelhub.model.dto.BookingResponse;
import com.khalouda.hotelhub.model.entity.User;
import com.khalouda.hotelhub.service.BookingService;
import com.khalouda.hotelhub.service.UtilityService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.khalouda.hotelhub.service.RefundService;
import com.khalouda.hotelhub.security.Caller;
import com.khalouda.hotelhub.model.dto.AfterSaleQuoteResponse;

@RestController
@RequestMapping("/api/v1/bookings")
@RequiredArgsConstructor
public class BookingController {

    private final BookingService bookingService;
    private final RefundService refundService;

    @PostMapping
    public BookingResponse create(@RequestHeader("Idempotency-Key") String idempotencyKey,
                                  @RequestBody BookingRequest request) {
        User user = UtilityService.getCurrentUser();
        return bookingService.create(user.getId(), idempotencyKey, request);
    }

    @GetMapping("/{id}")
    public BookingResponse get(@PathVariable Long id) {
        BookingResponse booking = bookingService.get(id);
        Caller.current().requireAccess(booking.userId());
        return booking;
    }

    /** What a refund or reschedule of this booking would be, by the rules, right now. */
    @GetMapping("/{id}/after-sale-quote")
    public AfterSaleQuoteResponse afterSaleQuote(@PathVariable Long id) {
        Caller.current().requireAccess(bookingService.require(id).getUserId());
        return refundService.quote(id);
    }

    @PostMapping("/{id}/cancel")
    public BookingResponse cancel(@PathVariable Long id) {
        User user = UtilityService.getCurrentUser();
        return bookingService.cancel(user.getId(), id);
    }
}
