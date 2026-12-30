package com.khalouda.hotelhub.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.khalouda.hotelhub.exception.NotFoundException;
import com.khalouda.hotelhub.model.dto.PaymentResponse;
import com.khalouda.hotelhub.model.entity.Booking;
import com.khalouda.hotelhub.model.entity.Payment;
import com.khalouda.hotelhub.model.enums.BookingStatus;
import com.khalouda.hotelhub.model.enums.PaymentStatus;
import com.khalouda.hotelhub.repository.BookingRepository;
import com.khalouda.hotelhub.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final BookingRepository bookingRepository;
    private final OutboxService outboxService;

    @Transactional
    public PaymentResponse pay(Long bookingId, String channel, String transactionNo) {
        if (transactionNo == null || transactionNo.isBlank()) {
            throw new IllegalArgumentException("transactionNo is required");
        }
        Payment existing = paymentRepository.selectOne(new QueryWrapper<Payment>()
                .eq("transaction_no", transactionNo));
        if (existing != null) {
            if (!existing.getBookingId().equals(bookingId)) {
                throw new IllegalStateException("transactionNo already used for another booking");
            }
            return toResponse(existing);
        }
        Booking booking = bookingRepository.selectById(bookingId);
        if (booking == null) {
            throw new NotFoundException("booking not found: " + bookingId);
        }
        // Compare-and-set instead of read-then-write: a payment callback can arrive in the same
        // instant the timeout job releases the booking. Only one of them finds it PENDING; if the
        // release won, the stock is already back on sale and this payment must not be recorded
        // as successful.
        if (bookingRepository.transition(bookingId, BookingStatus.PENDING.name(), BookingStatus.PAID.name()) == 0) {
            Payment raced = paymentRepository.selectOne(new QueryWrapper<Payment>()
                    .eq("transaction_no", transactionNo).last("FOR UPDATE"));
            if (raced != null) {
                return toResponse(raced);
            }
            throw new IllegalStateException("booking is not pending: "
                    + bookingRepository.selectById(bookingId).getStatus());
        }
        LocalDateTime now = LocalDateTime.now();
        Payment payment = Payment.builder()
                .bookingId(bookingId)
                .amount(booking.getAmount())
                .status(PaymentStatus.SUCCESSFUL)
                .channel(channel)
                .transactionNo(transactionNo)
                .paidAt(now)
                .createdAt(now)
                .updatedAt(now)
                .build();
        try {
            paymentRepository.insert(payment);
        } catch (DuplicateKeyException e) {
            // The transaction number is already recorded for another booking; roll back.
            throw new IllegalStateException("transactionNo already used: " + transactionNo, e);
        }
        outboxService.enqueue("BOOKING", String.valueOf(bookingId), "BOOKING_PAID",
                Map.of("bookingId", bookingId, "amount", booking.getAmount(), "transactionNo", transactionNo));
        return toResponse(payment);
    }

    public PaymentResponse getByBooking(Long bookingId) {
        Payment payment = paymentRepository.selectOne(new QueryWrapper<Payment>()
                .eq("booking_id", bookingId).orderByDesc("id").last("LIMIT 1"));
        if (payment == null) {
            throw new NotFoundException("payment not found for booking: " + bookingId);
        }
        return toResponse(payment);
    }

    private PaymentResponse toResponse(Payment payment) {
        return new PaymentResponse(payment.getId(), payment.getBookingId(), payment.getAmount(),
                payment.getStatus().name(), payment.getTransactionNo());
    }
}
