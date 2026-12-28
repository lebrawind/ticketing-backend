package com.khalouda.hotelhub.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.khalouda.hotelhub.model.dto.AdminSummaryResponse;
import com.khalouda.hotelhub.model.dto.BookingAdminRow;
import com.khalouda.hotelhub.model.dto.OutboxAdminRow;
import com.khalouda.hotelhub.model.dto.RefundAdminRow;
import com.khalouda.hotelhub.model.dto.SessionAdminRow;
import com.khalouda.hotelhub.model.entity.Booking;
import com.khalouda.hotelhub.model.entity.Outbox;
import com.khalouda.hotelhub.model.entity.Payment;
import com.khalouda.hotelhub.model.entity.Refund;
import com.khalouda.hotelhub.model.entity.Session;
import com.khalouda.hotelhub.model.enums.BookingStatus;
import com.khalouda.hotelhub.model.enums.OutboxStatus;
import com.khalouda.hotelhub.model.enums.PaymentStatus;
import com.khalouda.hotelhub.repository.BookingRepository;
import com.khalouda.hotelhub.repository.OutboxRepository;
import com.khalouda.hotelhub.repository.PaymentRepository;
import com.khalouda.hotelhub.repository.RefundRepository;
import com.khalouda.hotelhub.repository.SessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AdminService {

    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final RefundRepository refundRepository;
    private final SessionRepository sessionRepository;
    private final OutboxRepository outboxRepository;

    public AdminSummaryResponse summary() {
        long pending = bookingRepository.selectCount(new QueryWrapper<Booking>().eq("status", BookingStatus.PENDING.name()));
        long paid = bookingRepository.selectCount(new QueryWrapper<Booking>().eq("status", BookingStatus.PAID.name()));
        long cancelled = bookingRepository.selectCount(new QueryWrapper<Booking>().eq("status", BookingStatus.CANCELLED.name()));
        long refunded = bookingRepository.selectCount(new QueryWrapper<Booking>().eq("status", BookingStatus.REFUNDED.name()));
        long rescheduled = bookingRepository.selectCount(new QueryWrapper<Booking>().eq("status", BookingStatus.RESCHEDULED.name()));
        long paymentsSuccessful = paymentRepository.selectCount(new QueryWrapper<Payment>().eq("status", PaymentStatus.SUCCESSFUL.name()));
        long refundsCount = refundRepository.selectCount(null);
        long sessionsCount = sessionRepository.selectCount(null);
        long outboxNew = outboxRepository.selectCount(new QueryWrapper<Outbox>().eq("status", OutboxStatus.NEW.name()));
        long outboxSent = outboxRepository.selectCount(new QueryWrapper<Outbox>().eq("status", OutboxStatus.SENT.name()));
        long outboxFailed = outboxRepository.selectCount(new QueryWrapper<Outbox>().eq("status", OutboxStatus.FAILED.name()));
        return new AdminSummaryResponse(
                pending, paid, cancelled, refunded, rescheduled,
                paymentsSuccessful, refundsCount, sessionsCount,
                outboxNew, outboxSent, outboxFailed
        );
    }

    public List<BookingAdminRow> listBookings(String status, int page, int size) {
        QueryWrapper<Booking> wrapper = new QueryWrapper<>();
        if (status != null && !status.isBlank()) {
            wrapper.eq("status", status);
        }
        wrapper.orderByDesc("id")
                .last("LIMIT " + size + " OFFSET " + (page - 1) * size);
        return bookingRepository.selectList(wrapper).stream().map(this::toBookingRow).toList();
    }

    public long countBookings(String status) {
        QueryWrapper<Booking> wrapper = new QueryWrapper<>();
        if (status != null && !status.isBlank()) {
            wrapper.eq("status", status);
        }
        return bookingRepository.selectCount(wrapper);
    }

    public List<RefundAdminRow> listRefunds(int page, int size) {
        QueryWrapper<Refund> wrapper = new QueryWrapper<Refund>()
                .orderByDesc("id")
                .last("LIMIT " + size + " OFFSET " + (page - 1) * size);
        return refundRepository.selectList(wrapper).stream().map(this::toRefundRow).toList();
    }

    public long countRefunds() {
        return refundRepository.selectCount(null);
    }

    public List<OutboxAdminRow> listOutbox(String status, int page, int size) {
        QueryWrapper<Outbox> wrapper = new QueryWrapper<>();
        if (status != null && !status.isBlank()) {
            wrapper.eq("status", status);
        }
        wrapper.orderByDesc("id").last("LIMIT " + size + " OFFSET " + (page - 1) * size);
        return outboxRepository.selectList(wrapper).stream().map(this::toOutboxRow).toList();
    }

    public long countOutbox(String status) {
        QueryWrapper<Outbox> wrapper = new QueryWrapper<>();
        if (status != null && !status.isBlank()) {
            wrapper.eq("status", status);
        }
        return outboxRepository.selectCount(wrapper);
    }

    public List<SessionAdminRow> listSessions(int page, int size) {
        QueryWrapper<Session> wrapper = new QueryWrapper<Session>()
                .orderByDesc("id")
                .last("LIMIT " + size + " OFFSET " + (page - 1) * size);
        return sessionRepository.selectList(wrapper).stream().map(this::toSessionRow).toList();
    }

    public long countSessions() {
        return sessionRepository.selectCount(null);
    }

    private BookingAdminRow toBookingRow(Booking booking) {
        return new BookingAdminRow(
                booking.getId(),
                booking.getUserId(),
                booking.getSessionId(),
                booking.getTicketTypeId(),
                booking.getSeatId(),
                booking.getQuantity(),
                booking.getAmount(),
                booking.getStatus().name(),
                booking.getIdempotencyKey(),
                booking.getExpireAt(),
                booking.getCreatedAt()
        );
    }

    private RefundAdminRow toRefundRow(Refund refund) {
        return new RefundAdminRow(
                refund.getId(),
                refund.getBookingId(),
                refund.getAmount(),
                refund.getFeeAmount(),
                refund.getReason(),
                refund.getStatus().name(),
                refund.getIdempotencyKey(),
                refund.getApprovalId(),
                refund.getCreatedAt()
        );
    }

    private OutboxAdminRow toOutboxRow(Outbox outbox) {
        return new OutboxAdminRow(
                outbox.getId(),
                outbox.getAggregateType(),
                outbox.getAggregateId(),
                outbox.getEventType(),
                outbox.getStatus().name(),
                outbox.getRetryCount(),
                outbox.getNextRetryAt(),
                outbox.getCreatedAt(),
                outbox.getUpdatedAt()
        );
    }

    private SessionAdminRow toSessionRow(Session session) {
        return new SessionAdminRow(
                session.getId(),
                session.getVenueId(),
                session.getTitle(),
                session.getStartTime(),
                session.getEndTime(),
                session.getStatus(),
                session.getTotalQuota(),
                session.getAvailableQuota()
        );
    }
}