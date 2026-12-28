package com.khalouda.hotelhub.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.khalouda.hotelhub.model.entity.Booking;
import com.khalouda.hotelhub.model.entity.Outbox;
import com.khalouda.hotelhub.model.entity.Payment;
import com.khalouda.hotelhub.model.entity.Refund;
import com.khalouda.hotelhub.model.enums.BookingStatus;
import com.khalouda.hotelhub.model.enums.OutboxStatus;
import com.khalouda.hotelhub.model.enums.PaymentStatus;
import com.khalouda.hotelhub.model.enums.RefundStatus;
import com.khalouda.hotelhub.repository.BookingRepository;
import com.khalouda.hotelhub.repository.OutboxRepository;
import com.khalouda.hotelhub.repository.PaymentRepository;
import com.khalouda.hotelhub.repository.RefundRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class ReconciliationService {

    static final int MAX_OUTBOX_RETRIES = 5;

    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final RefundRepository refundRepository;
    private final OutboxRepository outboxRepository;

    @Scheduled(fixedDelay = 60000)
    public void scheduledReconcile() {
        try {
            Map<String, Object> report = report();
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> mismatches = (List<Map<String, Object>>) report.get("mismatches");
            if (!mismatches.isEmpty()) {
                log.warn("[reconciliation] {} inconsistency(ies) detected", mismatches.size());
                mismatches.forEach(m -> log.warn("[reconciliation] {}: {}", m.get("type"), m));
            }
        } catch (Exception e) {
            log.warn("[reconciliation] scan failed: {}", e.getMessage());
        }
    }

    /**
     * Detects cross-aggregate inconsistencies. Detection only — auto-repair is a
     * separate, human-triggered decision (audit first, then fix).
     */
    public Map<String, Object> report() {
        List<Map<String, Object>> mismatches = new ArrayList<>();

        // 1. PAID booking without a SUCCESSFUL payment
        for (Booking booking : bookingRepository.selectList(
                new QueryWrapper<Booking>().eq("status", BookingStatus.PAID.name()))) {
            Payment payment = paymentRepository.selectOne(new QueryWrapper<Payment>()
                    .eq("booking_id", booking.getId())
                    .eq("status", PaymentStatus.SUCCESSFUL.name())
                    .last("LIMIT 1"));
            if (payment == null) {
                mismatches.add(mismatch("PAID_BOOKING_WITHOUT_PAYMENT", booking.getId(), null));
            }
        }

        // 2. REFUNDED booking without a SUCCESS refund
        for (Booking booking : bookingRepository.selectList(
                new QueryWrapper<Booking>().eq("status", BookingStatus.REFUNDED.name()))) {
            Refund refund = refundRepository.selectOne(new QueryWrapper<Refund>()
                    .eq("booking_id", booking.getId())
                    .eq("status", RefundStatus.SUCCESS.name())
                    .last("LIMIT 1"));
            if (refund == null) {
                mismatches.add(mismatch("REFUNDED_BOOKING_WITHOUT_REFUND", booking.getId(), null));
            }
        }

        // 3. SUCCESS refund whose booking is not REFUNDED
        for (Refund refund : refundRepository.selectList(
                new QueryWrapper<Refund>().eq("status", RefundStatus.SUCCESS.name()))) {
            Booking booking = bookingRepository.selectById(refund.getBookingId());
            if (booking == null || booking.getStatus() != BookingStatus.REFUNDED) {
                mismatches.add(mismatch("SUCCESS_REFUND_BOOKING_NOT_REFUNDED",
                        refund.getBookingId(), refund.getId()));
            }
        }

        // 4. Outbox events stuck in FAILED beyond max retries
        for (Outbox outbox : outboxRepository.selectList(new QueryWrapper<Outbox>()
                .eq("status", OutboxStatus.FAILED.name())
                .ge("retry_count", MAX_OUTBOX_RETRIES))) {
            mismatches.add(mismatch("OUTBOX_EXHAUSTED_RETRIES", outbox.getId(), outbox.getEventType()));
        }

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("checked_at", LocalDateTime.now().toString());
        report.put("mismatch_count", mismatches.size());
        report.put("mismatches", mismatches);
        report.put("healthy", mismatches.isEmpty());
        return report;
    }

    private Map<String, Object> mismatch(String type, Object refA, Object refB) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("type", type);
        item.put("refA", String.valueOf(refA));
        item.put("refB", String.valueOf(refB));
        return item;
    }
}