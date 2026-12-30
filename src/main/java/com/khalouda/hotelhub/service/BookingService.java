package com.khalouda.hotelhub.service;

import com.khalouda.hotelhub.exception.NotFoundException;
import org.springframework.security.access.AccessDeniedException;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.khalouda.hotelhub.model.dto.BookingRequest;
import com.khalouda.hotelhub.model.dto.BookingResponse;
import com.khalouda.hotelhub.model.entity.Booking;
import com.khalouda.hotelhub.model.entity.SeatInventory;
import com.khalouda.hotelhub.model.entity.Session;
import com.khalouda.hotelhub.model.entity.TicketType;
import com.khalouda.hotelhub.model.enums.BookingStatus;
import com.khalouda.hotelhub.model.enums.SeatStatus;
import com.khalouda.hotelhub.repository.BookingRepository;
import com.khalouda.hotelhub.repository.SeatInventoryRepository;
import com.khalouda.hotelhub.repository.SessionRepository;
import com.khalouda.hotelhub.repository.TicketTypeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class BookingService {

    private final BookingRepository bookingRepository;
    private final TicketTypeRepository ticketTypeRepository;
    private final SessionRepository sessionRepository;
    private final SeatInventoryRepository seatInventoryRepository;
    private final StockRedisService stockRedisService;
    private final OutboxService outboxService;

    @Transactional
    public BookingResponse create(Long userId, String idempotencyKey, BookingRequest request) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key is required");
        }
        int quantity = request.quantity() == null ? 1 : request.quantity();
        if (quantity <= 0) {
            throw new IllegalArgumentException("quantity must be positive");
        }

        Booking existing = bookingRepository.selectOne(new QueryWrapper<Booking>()
                .eq("idempotency_key", idempotencyKey));
        if (existing != null) {
            return toResponse(existing);
        }

        TicketType ticketType = ticketTypeRepository.selectById(request.ticketTypeId());
        if (ticketType == null || !ticketType.getSessionId().equals(request.sessionId())) {
            throw new IllegalArgumentException("ticket type not found for session: " + request.ticketTypeId());
        }
        if (ticketType.getRemaining() < quantity) {
            throw new IllegalStateException("insufficient ticket quota");
        }

        Session session = sessionRepository.selectById(request.sessionId());
        if (session == null) {
            throw new IllegalArgumentException("session not found: " + request.sessionId());
        }
        if (session.getAvailableQuota() < quantity) {
            throw new IllegalStateException("insufficient session quota");
        }

        boolean redisDeducted = false;
        boolean ticketDeducted = false;
        boolean sessionDeducted = false;
        SeatInventory soldSeat = null;
        try {
            Long redisRemaining = stockRedisService.tryDecrement(ticketType.getId(), quantity);
            if (redisRemaining != null) {
                if (redisRemaining == -2L) {
                    stockRedisService.initStock(ticketType.getId(), ticketType.getRemaining());
                    redisRemaining = stockRedisService.tryDecrement(ticketType.getId(), quantity);
                }
                if (redisRemaining != null && redisRemaining < 0) {
                    throw new IllegalStateException("insufficient ticket quota");
                }
                redisDeducted = redisRemaining != null && redisRemaining >= 0;
            }

            if (ticketTypeRepository.deductRemaining(ticketType.getId(), quantity) == 0) {
                throw new IllegalStateException("insufficient ticket quota");
            }
            ticketDeducted = true;

            if (sessionRepository.deductQuota(request.sessionId(), quantity) == 0) {
                throw new IllegalStateException("insufficient session quota");
            }
            sessionDeducted = true;

            LocalDateTime now = LocalDateTime.now();
            if (request.seatId() != null) {
                if (quantity != 1) {
                    throw new IllegalArgumentException("seat booking requires quantity=1");
                }
                SeatInventory inventory = seatInventoryRepository.selectOne(new QueryWrapper<SeatInventory>()
                        .eq("session_id", request.sessionId())
                        .eq("seat_id", request.seatId()));
                if (inventory == null) {
                    inventory = SeatInventory.builder()
                            .sessionId(request.sessionId())
                            .seatId(request.seatId())
                            .status(SeatStatus.FREE)
                            .version(0)
                            .updatedAt(now)
                            .build();
                    seatInventoryRepository.insert(inventory);
                }
                if (inventory.getStatus() != SeatStatus.FREE) {
                    throw new IllegalStateException("seat is not available: " + request.seatId());
                }
                inventory.setStatus(SeatStatus.SOLD);
                inventory.setUpdatedAt(now);
                if (seatInventoryRepository.updateById(inventory) == 0) {
                    throw new IllegalStateException("concurrent seat update, please retry");
                }
                soldSeat = inventory;
            }

            BigDecimal amount = ticketType.getPrice().multiply(BigDecimal.valueOf(quantity));
            Booking booking = Booking.builder()
                    .userId(userId)
                    .sessionId(request.sessionId())
                    .ticketTypeId(request.ticketTypeId())
                    .seatId(request.seatId())
                    .quantity(quantity)
                    .amount(amount)
                    .status(BookingStatus.PENDING)
                    .idempotencyKey(idempotencyKey)
                    .expireAt(now.plusMinutes(15))
                    .version(0)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();
            try {
                bookingRepository.insert(booking);
            } catch (DuplicateKeyException e) {
                compensate(ticketType.getId(), request.sessionId(), quantity, soldSeat,
                        ticketDeducted, sessionDeducted, redisDeducted);
                ticketDeducted = false;
                sessionDeducted = false;
                redisDeducted = false;
                soldSeat = null;
                Booking raced = bookingRepository.selectOne(new QueryWrapper<Booking>()
                        .eq("idempotency_key", idempotencyKey));
                if (raced != null) {
                    return toResponse(raced);
                }
                throw e;
            }
            outboxService.enqueue("BOOKING", String.valueOf(booking.getId()), "BOOKING_CREATED",
                    java.util.Map.of(
                            "bookingId", booking.getId(),
                            "sessionId", booking.getSessionId(),
                            "ticketTypeId", booking.getTicketTypeId(),
                            "userId", booking.getUserId(),
                            "amount", booking.getAmount(),
                            "status", booking.getStatus().name()
                    ));
            return toResponse(booking);
        } catch (RuntimeException e) {
            compensate(ticketType.getId(), request.sessionId(), quantity, soldSeat,
                    ticketDeducted, sessionDeducted, redisDeducted);
            throw e;
        }
    }

    private void compensate(Long ticketTypeId, Long sessionId, int quantity, SeatInventory soldSeat,
                            boolean ticketDeducted, boolean sessionDeducted, boolean redisDeducted) {
        if (soldSeat != null) {
            soldSeat.setStatus(SeatStatus.FREE);
            soldSeat.setUpdatedAt(LocalDateTime.now());
            seatInventoryRepository.updateById(soldSeat);
        }
        if (sessionDeducted) {
            sessionRepository.restoreQuota(sessionId, quantity);
        }
        if (ticketDeducted) {
            ticketTypeRepository.restoreRemaining(ticketTypeId, quantity);
        }
        if (redisDeducted) {
            stockRedisService.increment(ticketTypeId, quantity);
        }
    }

    public BookingResponse get(Long id) {
        return toResponse(require(id));
    }

    public Booking require(Long id) {
        Booking booking = bookingRepository.selectById(id);
        if (booking == null) {
            throw new NotFoundException("booking not found: " + id);
        }
        return booking;
    }

    @Transactional
    public BookingResponse cancel(Long userId, Long bookingId) {
        Booking booking = require(bookingId);
        if (!booking.getUserId().equals(userId)) {
            throw new AccessDeniedException("booking belongs to another user");
        }
        if (!release(booking, "BOOKING_CANCELLED")) {
            throw new IllegalStateException("only PENDING bookings can be cancelled");
        }
        return toResponse(booking);
    }

    @Transactional
    public BookingResponse timeoutCancel(Long bookingId) {
        Booking booking = bookingRepository.selectById(bookingId);
        if (booking == null) {
            return null;
        }
        if (release(booking, "BOOKING_EXPIRED")) {
            log.info("[timeout] released booking {}", bookingId);
        }
        return toResponse(booking);
    }

    /**
     * PENDING -> CANCELLED and give the inventory back. The status change is a compare-and-set,
     * so when a payment lands at the same moment exactly one side wins: either the booking is
     * paid and keeps its stock, or it is cancelled and the stock is restored once.
     *
     * @return false if the booking was no longer PENDING (nothing was changed)
     */
    private boolean release(Booking booking, String eventType) {
        if (bookingRepository.transition(booking.getId(), BookingStatus.PENDING.name(),
                BookingStatus.CANCELLED.name()) == 0) {
            Booking latest = bookingRepository.selectById(booking.getId());
            if (latest != null) {
                booking.setStatus(latest.getStatus());
            }
            return false;
        }
        LocalDateTime now = LocalDateTime.now();
        booking.setStatus(BookingStatus.CANCELLED);
        booking.setUpdatedAt(now);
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
        outboxService.enqueue("BOOKING", String.valueOf(booking.getId()), eventType,
                java.util.Map.of(
                        "bookingId", booking.getId(),
                        "sessionId", booking.getSessionId(),
                        "ticketTypeId", booking.getTicketTypeId(),
                        "userId", booking.getUserId(),
                        "status", booking.getStatus().name()
                ));
        return true;
    }

    private BookingResponse toResponse(Booking booking) {
        return new BookingResponse(booking.getId(), booking.getUserId(), booking.getSessionId(),
                booking.getTicketTypeId(), booking.getSeatId(), booking.getQuantity(),
                booking.getAmount(), booking.getStatus().name(), booking.getExpireAt());
    }
}
