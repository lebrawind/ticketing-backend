package com.khalouda.hotelhub.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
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
            return toResponse(existing);
        }
        Booking booking = bookingRepository.selectById(bookingId);
        if (booking == null) {
            throw new IllegalArgumentException("booking not found: " + bookingId);
        }
        if (booking.getStatus() != BookingStatus.PENDING) {
            throw new IllegalStateException("booking is not pending: " + booking.getStatus());
        }

        LocalDateTime now = LocalDateTime.now();
        booking.setStatus(BookingStatus.PAID);
        booking.setUpdatedAt(now);
        bookingRepository.updateById(booking);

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
            Payment raced = paymentRepository.selectOne(new QueryWrapper<Payment>()
                    .eq("transaction_no", transactionNo));
            if (raced != null) {
                return toResponse(raced);
            }
            throw e;
        }
        outboxService.enqueue("BOOKING", String.valueOf(bookingId), "BOOKING_PAID",
                Map.of("bookingId", bookingId, "amount", booking.getAmount(), "transactionNo", transactionNo));
        return toResponse(payment);
    }

    public PaymentResponse getByBooking(Long bookingId) {
        Payment payment = paymentRepository.selectOne(new QueryWrapper<Payment>()
                .eq("booking_id", bookingId).orderByDesc("id").last("LIMIT 1"));
        if (payment == null) {
            throw new IllegalArgumentException("payment not found for booking: " + bookingId);
        }
        return toResponse(payment);
    }

    private PaymentResponse toResponse(Payment payment) {
        return new PaymentResponse(payment.getId(), payment.getBookingId(), payment.getAmount(),
                payment.getStatus().name(), payment.getTransactionNo());
    }
}
