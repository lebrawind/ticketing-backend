package com.khalouda.hotelhub.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.khalouda.hotelhub.exception.NotFoundException;
import com.khalouda.hotelhub.model.dto.AfterSaleQuoteResponse;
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
import com.khalouda.hotelhub.repository.TicketTypeRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RefundService {

    /** Reschedule is only possible more than this many hours before the session starts. */
    static final int RESCHEDULE_CUTOFF_HOURS = 2;

    private final RefundRepository refundRepository;
    private final BookingRepository bookingRepository;
    private final SeatInventoryRepository seatInventoryRepository;
    private final SessionRepository sessionRepository;
    private final TicketTypeRepository ticketTypeRepository;
    private final RefundRuleService refundRuleService;
    private final StockRedisService stockRedisService;
    private final OutboxService outboxService;

    /** What the rules allow for this booking right now. Read-only. */
    public AfterSaleQuoteResponse quote(Long bookingId) {
        Booking booking = bookingRepository.selectById(bookingId);
        if (booking == null) {
            throw new NotFoundException("booking not found: " + bookingId);
        }
        return quoteFor(booking);
    }

    public AfterSaleQuoteResponse quoteFor(Booking booking) {
        Session session = sessionRepository.selectById(booking.getSessionId());
        LocalDateTime start = session == null ? null : session.getStartTime();
        LocalDateTime now = LocalDateTime.now();
        boolean started = start == null || !start.isAfter(now);

        RefundRuleService.Fee fee = refundRuleService.calculate(start, booking.getAmount());

        String blocked = null;
        if (booking.getStatus() != BookingStatus.PAID) {
            blocked = "only PAID bookings can be refunded or rescheduled, status=" + booking.getStatus();
        } else if (started) {
            blocked = "session already started";
        }
        boolean refundable = blocked == null;

        String rescheduleBlocked = blocked;
        if (rescheduleBlocked == null && !start.isAfter(now.plusHours(RESCHEDULE_CUTOFF_HOURS))) {
            rescheduleBlocked = "reschedule is only allowed more than " + RESCHEDULE_CUTOFF_HOURS
                    + " hours before start";
        }

        return new AfterSaleQuoteResponse(
                booking.getId(),
                booking.getStatus().name(),
                booking.getAmount(),
                booking.getSessionId(),
                start,
                RefundRuleService.hoursUntil(start),
                fee.rate(),
                refundable ? fee.amount() : BigDecimal.ZERO.setScale(2),
                refundable ? booking.getAmount().subtract(fee.amount()) : BigDecimal.ZERO.setScale(2),
                refundable,
                refundable ? "" : blocked,
                rescheduleBlocked == null,
                rescheduleBlocked == null ? "" : rescheduleBlocked
        );
    }

    /**
     * Refunds a PAID booking and returns its inventory to sale.
     *
     * @param userId the user the refund is made for, or {@code null} for an admin
     */
    @Transactional
    public RefundResponse create(Long userId, Long bookingId, String idempotencyKey, RefundRequest request) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key is required");
        }
        Refund existing = refundRepository.selectOne(new QueryWrapper<Refund>()
                .eq("idempotency_key", idempotencyKey));
        if (existing != null) {
            return replay(existing, bookingId);
        }
        Booking booking = bookingRepository.selectById(bookingId);
        if (booking == null) {
            throw new NotFoundException("booking not found: " + bookingId);
        }
        if (userId != null && !booking.getUserId().equals(userId)) {
            throw new AccessDeniedException("booking belongs to another user");
        }
        AfterSaleQuoteResponse quote = quoteFor(booking);
        if (!quote.refundable()) {
            throw new IllegalStateException(quote.refundReason());
        }

        // The rule amount is a ceiling. A caller may ask for less (goodwill is never more
        // than the rules allow), but never for more: the amount field is not a way to
        // move money the fee rules did not grant.
        BigDecimal refundAmount = quote.refundAmount();
        if (request != null && request.amount() != null) {
            if (request.amount().signum() <= 0) {
                throw new IllegalArgumentException("refund amount must be positive");
            }
            if (request.amount().compareTo(quote.refundAmount()) > 0) {
                throw new IllegalArgumentException("refund amount " + request.amount()
                        + " exceeds the refundable amount " + quote.refundAmount());
            }
            refundAmount = request.amount();
        }

        // Claim the booking first: of two concurrent refunds only one flips PAID -> REFUNDED.
        if (bookingRepository.transition(bookingId, BookingStatus.PAID.name(), BookingStatus.REFUNDED.name()) == 0) {
            // Lost the race. If the winner was a retry of this very request, answer with its result
            // (a locking read, so we see what it committed despite our older snapshot).
            Refund raced = refundRepository.selectOne(new QueryWrapper<Refund>()
                    .eq("idempotency_key", idempotencyKey).last("FOR UPDATE"));
            if (raced != null) {
                return replay(raced, bookingId);
            }
            throw new IllegalStateException("booking is no longer PAID");
        }

        LocalDateTime now = LocalDateTime.now();
        Refund refund = Refund.builder()
                .bookingId(bookingId)
                .amount(refundAmount)
                .feeAmount(quote.feeAmount())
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
            // Same key raced us; the surrounding transaction rolls our status change back.
            throw new IllegalStateException("a refund with this Idempotency-Key is being processed, retry", e);
        }

        releaseInventory(booking, now);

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

    /** A refunded ticket goes back on sale: ticket-type stock, session quota, seat, Redis counter. */
    private void releaseInventory(Booking booking, LocalDateTime now) {
        ticketTypeRepository.restoreRemaining(booking.getTicketTypeId(), booking.getQuantity());
        sessionRepository.restoreQuota(booking.getSessionId(), booking.getQuantity());
        if (booking.getSeatId() != null) {
            SeatInventory inventory = seatInventoryRepository.selectOne(new QueryWrapper<SeatInventory>()
                    .eq("session_id", booking.getSessionId())
                    .eq("seat_id", booking.getSeatId()));
            if (inventory != null) {
                inventory.setStatus(SeatStatus.FREE);
                inventory.setUpdatedAt(now);
                seatInventoryRepository.updateById(inventory);
            }
        }
        stockRedisService.increment(booking.getTicketTypeId(), booking.getQuantity());
    }

    /** An idempotency key replays its original result, but only for the booking it was used on. */
    private RefundResponse replay(Refund existing, Long bookingId) {
        if (!existing.getBookingId().equals(bookingId)) {
            throw new IllegalStateException("Idempotency-Key was already used for another booking");
        }
        return toResponse(existing);
    }

    public RefundResponse get(Long id) {
        return toResponse(require(id));
    }

    public Refund require(Long id) {
        Refund refund = refundRepository.selectById(id);
        if (refund == null) {
            throw new NotFoundException("refund not found: " + id);
        }
        return refund;
    }

    private RefundResponse toResponse(Refund refund) {
        return new RefundResponse(refund.getId(), refund.getBookingId(), refund.getAmount(),
                refund.getFeeAmount(), refund.getStatus().name(), refund.getIdempotencyKey(), refund.getApprovalId());
    }
}
