package com.khalouda.hotelhub.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.khalouda.hotelhub.model.dto.RescheduleResponse;
import com.khalouda.hotelhub.model.entity.Booking;
import com.khalouda.hotelhub.model.entity.Reschedule;
import com.khalouda.hotelhub.model.entity.Session;
import com.khalouda.hotelhub.model.enums.BookingStatus;
import com.khalouda.hotelhub.repository.BookingRepository;
import com.khalouda.hotelhub.repository.RescheduleRepository;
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
public class RescheduleService {

    private final RescheduleRepository rescheduleRepository;
    private final BookingRepository bookingRepository;
    private final SessionRepository sessionRepository;
    private final OutboxService outboxService;

    @Transactional
    public RescheduleResponse create(Long userId, Long bookingId, Long toSessionId, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key is required");
        }
        Reschedule existing = rescheduleRepository.selectOne(new QueryWrapper<Reschedule>()
                .eq("idempotency_key", idempotencyKey));
        if (existing != null) {
            return toResponse(existing);
        }
        Booking booking = bookingRepository.selectById(bookingId);
        if (booking == null) {
            throw new IllegalArgumentException("booking not found: " + bookingId);
        }
        if (userId != null && !booking.getUserId().equals(userId)) {
            throw new IllegalStateException("not allowed to reschedule this booking");
        }
        if (booking.getStatus() != BookingStatus.PAID) {
            throw new IllegalStateException("only PAID bookings can be rescheduled, status=" + booking.getStatus());
        }
        if (toSessionId == null || toSessionId.equals(booking.getSessionId())) {
            throw new IllegalArgumentException("invalid target session: " + toSessionId);
        }
        Session fromSession = sessionRepository.selectById(booking.getSessionId());
        Session toSession = sessionRepository.selectById(toSessionId);
        if (toSession == null) {
            throw new IllegalArgumentException("target session not found: " + toSessionId);
        }
        if (fromSession != null && fromSession.getStartTime() != null
                && !fromSession.getStartTime().isAfter(LocalDateTime.now().plusHours(2))) {
            throw new IllegalStateException("reschedule is only allowed more than 2 hours before start");
        }
        if (toSession.getAvailableQuota() == null || toSession.getAvailableQuota() < booking.getQuantity()) {
            throw new IllegalStateException("target session has insufficient quota");
        }

        LocalDateTime now = LocalDateTime.now();
        toSession.setAvailableQuota(toSession.getAvailableQuota() - booking.getQuantity());
        toSession.setUpdatedAt(now);
        sessionRepository.updateById(toSession);
        if (fromSession != null) {
            fromSession.setAvailableQuota(fromSession.getAvailableQuota() + booking.getQuantity());
            fromSession.setUpdatedAt(now);
            sessionRepository.updateById(fromSession);
        }

        Long fromSessionId = booking.getSessionId();
        booking.setSessionId(toSessionId);
        booking.setStatus(BookingStatus.RESCHEDULED);
        booking.setUpdatedAt(now);
        bookingRepository.updateById(booking);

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
            Reschedule raced = rescheduleRepository.selectOne(new QueryWrapper<Reschedule>()
                    .eq("idempotency_key", idempotencyKey));
            if (raced != null) {
                return toResponse(raced);
            }
            throw e;
        }

        outboxService.enqueue("BOOKING", String.valueOf(bookingId), "BOOKING_RESCHEDULED",
                Map.of("bookingId", bookingId, "fromSessionId", fromSessionId, "toSessionId", toSessionId));
        return toResponse(reschedule);
    }

    private RescheduleResponse toResponse(Reschedule reschedule) {
        return new RescheduleResponse(reschedule.getId(), reschedule.getBookingId(),
                reschedule.getFromSessionId(), reschedule.getToSessionId(), reschedule.getFee(),
                reschedule.getStatus(), reschedule.getIdempotencyKey());
    }
}
