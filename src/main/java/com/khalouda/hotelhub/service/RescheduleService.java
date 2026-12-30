package com.khalouda.hotelhub.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.khalouda.hotelhub.exception.NotFoundException;
import com.khalouda.hotelhub.model.dto.AfterSaleQuoteResponse;
import com.khalouda.hotelhub.model.dto.RescheduleResponse;
import com.khalouda.hotelhub.model.entity.Booking;
import com.khalouda.hotelhub.model.entity.Reschedule;
import com.khalouda.hotelhub.model.entity.SeatInventory;
import com.khalouda.hotelhub.model.entity.Session;
import com.khalouda.hotelhub.model.entity.TicketType;
import com.khalouda.hotelhub.model.enums.SeatStatus;
import com.khalouda.hotelhub.repository.BookingRepository;
import com.khalouda.hotelhub.repository.RescheduleRepository;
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

/**
 * Moves a paid booking to another session of the same venue, in the same ticket tier and
 * at the same price, free of charge (rule R003). Inventory moves with it: the old session's
 * ticket type, quota and seat are released, the new one's are taken.
 */
@Service
@RequiredArgsConstructor
public class RescheduleService {
    private final RescheduleRepository rescheduleRepository;
    private final BookingRepository bookingRepository;
    private final SessionRepository sessionRepository;
    private final TicketTypeRepository ticketTypeRepository;
    private final SeatInventoryRepository seatInventoryRepository;
    private final RefundService refundService;
    private final StockRedisService stockRedisService;
    private final OutboxService outboxService;

    /**
     * @param userId the user the change is made for, or {@code null} for an admin
     */
    @Transactional
    public RescheduleResponse create(Long userId, Long bookingId, Long toSessionId, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key is required");
        }
        Reschedule existing = rescheduleRepository.selectOne(new QueryWrapper<Reschedule>()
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
        AfterSaleQuoteResponse quote = refundService.quoteFor(booking);
        if (!quote.reschedulable()) {
            throw new IllegalStateException(quote.rescheduleReason());
        }
        if (toSessionId == null || toSessionId.equals(booking.getSessionId())) {
            throw new IllegalArgumentException("invalid target session: " + toSessionId);
        }

        Session fromSession = sessionRepository.selectById(booking.getSessionId());
        Session toSession = sessionRepository.selectById(toSessionId);
        if (toSession == null) {
            throw new NotFoundException("target session not found: " + toSessionId);
        }
        if (!toSession.getVenueId().equals(fromSession.getVenueId())) {
            throw new IllegalStateException("target session is in a different venue");
        }
        if (!"ON_SALE".equals(toSession.getStatus()) || !toSession.getStartTime().isAfter(LocalDateTime.now())) {
            throw new IllegalStateException("target session is not on sale or has already started");
        }

        TicketType fromType = ticketTypeRepository.selectById(booking.getTicketTypeId());
        TicketType toType = fromType == null ? null : ticketTypeRepository.selectOne(new QueryWrapper<TicketType>()
                .eq("session_id", toSessionId)
                .eq("name", fromType.getName())
                .last("LIMIT 1"));
        if (toType == null) {
            throw new IllegalStateException("target session has no matching ticket tier");
        }
        if (toType.getPrice().compareTo(fromType.getPrice()) != 0) {
            throw new IllegalStateException("target ticket tier has a different price; refund and rebook instead");
        }

        int quantity = booking.getQuantity();
        Long fromSessionId = booking.getSessionId();
        boolean redisReserved = stockRedisService.reserve(toType.getId(), toType.getRemaining(), quantity);
        try {
            // Claim the booking first so two concurrent reschedules cannot both move it.
            if (bookingRepository.reschedule(bookingId, toSessionId, toType.getId()) == 0) {
                Reschedule raced = rescheduleRepository.selectOne(new QueryWrapper<Reschedule>()
                        .eq("idempotency_key", idempotencyKey).last("FOR UPDATE"));
                if (raced != null) {
                    if (redisReserved) {
                        stockRedisService.increment(toType.getId(), quantity);
                    }
                    return replay(raced, bookingId);
                }
                throw new IllegalStateException("booking is no longer PAID");
            }
            if (ticketTypeRepository.deductRemaining(toType.getId(), quantity) == 0) {
                throw new IllegalStateException("target ticket tier is sold out");
            }
            if (sessionRepository.deductQuota(toSessionId, quantity) == 0) {
                throw new IllegalStateException("target session has insufficient quota");
            }
            LocalDateTime now = LocalDateTime.now();
            moveSeat(booking, toSessionId, now);
            ticketTypeRepository.restoreRemaining(fromType.getId(), quantity);
            sessionRepository.restoreQuota(fromSessionId, quantity);

            Reschedule reschedule = Reschedule.builder()
                    .bookingId(bookingId)
                    .fromSessionId(fromSessionId)
                    .toSessionId(toSessionId)
                    .fee(BigDecimal.ZERO)
                    .status("SUCCESS")
                    .idempotencyKey(idempotencyKey)
                    .createdAt(now)
                    .build();
            try {
                rescheduleRepository.insert(reschedule);
            } catch (DuplicateKeyException e) {
                throw new IllegalStateException("a reschedule with this Idempotency-Key is being processed, retry", e);
            }
            outboxService.enqueue("BOOKING", String.valueOf(bookingId), "BOOKING_RESCHEDULED",
                    Map.of("bookingId", bookingId,
                            "fromSessionId", fromSessionId, "toSessionId", toSessionId,
                            "fromTicketTypeId", fromType.getId(), "toTicketTypeId", toType.getId()));
            stockRedisService.increment(fromType.getId(), quantity);
            return toResponse(reschedule);
        } catch (RuntimeException e) {
            // The database work rolls back with the transaction; the Redis counter does not.
            if (redisReserved) {
                stockRedisService.increment(toType.getId(), quantity);
            }
            throw e;
        }
    }

    /** A seated booking keeps its seat number: the same seat must still be free in the target session. */
    private void moveSeat(Booking booking, Long toSessionId, LocalDateTime now) {
        if (booking.getSeatId() == null) {
            return;
        }
        SeatInventory target = seatInventoryRepository.selectOne(new QueryWrapper<SeatInventory>()
                .eq("session_id", toSessionId)
                .eq("seat_id", booking.getSeatId()));
        if (target == null) {
            try {
                seatInventoryRepository.insert(SeatInventory.builder()
                        .sessionId(toSessionId)
                        .seatId(booking.getSeatId())
                        .status(SeatStatus.SOLD)
                        .version(0)
                        .updatedAt(now)
                        .build());
            } catch (DuplicateKeyException e) {
                throw new IllegalStateException("the same seat was just taken in the target session", e);
            }
        } else {
            if (target.getStatus() != SeatStatus.FREE) {
                throw new IllegalStateException("the same seat is not available in the target session");
            }
            target.setStatus(SeatStatus.SOLD);
            target.setUpdatedAt(now);
            if (seatInventoryRepository.updateById(target) == 0) {
                throw new IllegalStateException("the same seat was just taken in the target session");
            }
        }
        SeatInventory source = seatInventoryRepository.selectOne(new QueryWrapper<SeatInventory>()
                .eq("session_id", booking.getSessionId())
                .eq("seat_id", booking.getSeatId()));
        if (source != null) {
            source.setStatus(SeatStatus.FREE);
            source.setUpdatedAt(now);
            seatInventoryRepository.updateById(source);
        }
    }

    private RescheduleResponse replay(Reschedule existing, Long bookingId) {
        if (!existing.getBookingId().equals(bookingId)) {
            throw new IllegalStateException("Idempotency-Key was already used for another booking");
        }
        return toResponse(existing);
    }

    private RescheduleResponse toResponse(Reschedule reschedule) {
        return new RescheduleResponse(reschedule.getId(), reschedule.getBookingId(),
                reschedule.getFromSessionId(), reschedule.getToSessionId(), reschedule.getFee(),
                reschedule.getStatus(), reschedule.getIdempotencyKey());
    }
}
