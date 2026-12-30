package com.khalouda.hotelhub.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.khalouda.hotelhub.model.entity.Outbox;
import com.khalouda.hotelhub.model.enums.OutboxStatus;
import com.khalouda.hotelhub.repository.OutboxRepository;
import com.khalouda.hotelhub.repository.ReconciliationRepository;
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

    /** Each check reports at most this many rows; a larger number means "investigate", not "list". */
    static final int MAX_ROWS_PER_CHECK = 200;

    private final ReconciliationRepository reconciliationRepository;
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

        int limit = MAX_ROWS_PER_CHECK;
        // 1. PAID booking without a SUCCESSFUL payment
        for (Long bookingId : reconciliationRepository.paidBookingsWithoutPayment(limit)) {
            mismatches.add(mismatch("PAID_BOOKING_WITHOUT_PAYMENT", bookingId, null));
        }
        // 2. REFUNDED booking without a SUCCESS refund
        for (Long bookingId : reconciliationRepository.refundedBookingsWithoutRefund(limit)) {
            mismatches.add(mismatch("REFUNDED_BOOKING_WITHOUT_REFUND", bookingId, null));
        }
        // 3. SUCCESS refund whose booking is not REFUNDED
        for (Map<String, Object> row : reconciliationRepository.successRefundsOnNonRefundedBookings(limit)) {
            mismatches.add(mismatch("SUCCESS_REFUND_BOOKING_NOT_REFUNDED", row.get("bookingId"), row.get("refundId")));
        }
        // 5. Payment recorded as successful on a booking that was released or never marked paid
        for (Map<String, Object> row : reconciliationRepository.successfulPaymentsOnUnpaidBookings(limit)) {
            mismatches.add(mismatch("PAYMENT_ON_UNPAID_BOOKING", row.get("bookingId"), row.get("paymentId")));
        }
        // 6. Refund larger than what the booking cost
        for (Map<String, Object> row : reconciliationRepository.refundsAboveBookingAmount(limit)) {
            mismatches.add(mismatch("REFUND_ABOVE_BOOKING_AMOUNT", row.get("bookingId"), row.get("refundId")));
        }
        // 7. Ticket-type stock does not match the tickets held by live bookings
        for (Map<String, Object> row : reconciliationRepository.ticketStockMismatches(limit)) {
            mismatches.add(mismatch("TICKET_STOCK_MISMATCH", row.get("ticketTypeId"),
                    "sold=" + row.get("sold") + ",held=" + row.get("held")));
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