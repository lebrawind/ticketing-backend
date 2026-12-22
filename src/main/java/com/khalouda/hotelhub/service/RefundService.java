package com.khalouda.hotelhub.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.khalouda.hotelhub.model.dto.RefundRequest;
import com.khalouda.hotelhub.model.dto.RefundResponse;
import com.khalouda.hotelhub.model.entity.Booking;
import com.khalouda.hotelhub.model.entity.Refund;
import com.khalouda.hotelhub.model.entity.SeatInventory;
import com.khalouda.hotelhub.model.entity.Session;
import com.khalouda.hotelhub.model.enums.BookingStatus;
import com.khalouda.hotelhub.model.enums.RefundStatus;
import com.khalouda.hotelhub.model.enums.SeatStatus;
import com.khalouda.hotelhub.repository.BookingRepository;
import com.khalouda.hotelhub.repository.RefundRepository;
import com.khalouda.hotelhub.repository.SeatInventoryRepository;
import com.khalouda.hotelhub.repository.SessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class RefundService {

    private final RefundRepository refundRepository;
    private final BookingRepository bookingRepository;
    private final SeatInventoryRepository seatInventoryRepository;
    private final SessionRepository sessionRepository;
    private final RefundRuleService refundRuleService;
    private final OutboxService outboxService;

    @Transactional
    public RefundResponse create(Long userId, Long bookingId, String idempotencyKey, RefundRequest request) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key is required");
        }
        Refund existing = refundRepository.selectOne(new QueryWrapper<Refund>()
                .eq("idempotency_key", idempotencyKey));
        if (existing != null) {
            return toResponse(existing);
        }

        Booking booking = bookingRepository.selectById(bookingId);
        if (booking == null) {
            throw new IllegalArgumentException("booking not found: " + bookingId);
        }
        if (userId != null && !booking.getUserId().equals(userId)) {
            throw new IllegalStateException("not allowed to refund this booking");
        }
        if (booking.getStatus() != BookingStatus.PAID) {
            throw new IllegalStateException("only PAID bookings can be refunded, status=" + booking.getStatus());
        }
        Session session = sessionRepository.selectById(booking.getSessionId());
        if (session == null || session.getStartTime() == null
                || !session.getStartTime().isAfter(LocalDateTime.now())) {
            throw new IllegalStateException("session already started, refund not allowed");
        }

        BigDecimal fee = refundRuleService.calculateFee(booking.getSessionId(), booking.getAmount());
        BigDecimal refundAmount = booking.getAmount().subtract(fee);
        if (request != null && request.amount() != null) {
            if (request.amount().signum() < 0) {
                throw new IllegalArgumentException("refund amount must not be negative");
            }
            refundAmount = request.amount();
        }

        LocalDateTime now = LocalDateTime.now();
        Refund refund = Refund.builder()
                .bookingId(bookingId)
                .amount(refundAmount)
                .feeAmount(fee)
                .reason(request == null ? "" : request.reason())
                .status(RefundStatus.SUCCESS)
                .idempotencyKey(idempotencyKey)
                .approvalId(request == null ? null : request.approvalId())
                .createdAt(now)
                .updatedAt(now)
                .build();
        try {
            refundRepository.insert(refund);
        } catch (DuplicateKeyException e) {
            Refund raced = refundRepository.selectOne(new QueryWrapper<Refund>()
                    .eq("idempotency_key", idempotencyKey));
            if (raced != null) {
                return toResponse(raced);
            }
            throw e;
        }

        booking.setStatus(BookingStatus.REFUNDED);
        booking.setUpdatedAt(now);
        bookingRepository.updateById(booking);

        if (booking.getSeatId() != null) {
            SeatInventory inventory = seatInventoryRepository.selectOne(new QueryWrapper<SeatInventory>()
                    .eq("session_id", booking.getSessionId())
                    .eq("seat_id", booking.getSeatId()));
            if (inventory != null) {
                inventory.setStatus(SeatStatus.REFUNDED);
                inventory.setUpdatedAt(now);
                seatInventoryRepository.updateById(inventory);
            }
        }

        outboxService.enqueue("REFUND", String.valueOf(refund.getId()), "REFUND_SUCCEEDED",
                Map.of(
                        "refundId", refund.getId(),
                        "bookingId", bookingId,
                        "amount", refund.getAmount(),
                        "feeAmount", refund.getFeeAmount(),
                        "idempotencyKey", idempotencyKey,
                        "approvalId", refund.getApprovalId() == null ? "" : refund.getApprovalId()
                ));
        return toResponse(refund);
    }

    public RefundResponse get(Long id) {
        Refund refund = refundRepository.selectById(id);
        if (refund == null) {
            throw new IllegalArgumentException("refund not found: " + id);
        }
        return toResponse(refund);
    }

    private RefundResponse toResponse(Refund refund) {
        return new RefundResponse(refund.getId(), refund.getBookingId(), refund.getAmount(),
                refund.getFeeAmount(), refund.getStatus().name(), refund.getIdempotencyKey(), refund.getApprovalId());
    }
}
