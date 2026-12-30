package com.khalouda.hotelhub;

import com.khalouda.hotelhub.model.dto.BookingRequest;
import com.khalouda.hotelhub.model.dto.BookingResponse;
import com.khalouda.hotelhub.model.dto.PaymentResponse;
import com.khalouda.hotelhub.model.dto.RefundRequest;
import com.khalouda.hotelhub.model.dto.RefundResponse;
import com.khalouda.hotelhub.model.dto.RescheduleResponse;
import com.khalouda.hotelhub.model.dto.SeatRequest;
import com.khalouda.hotelhub.model.dto.SeatResponse;
import com.khalouda.hotelhub.model.dto.SessionRequest;
import com.khalouda.hotelhub.model.dto.SessionResponse;
import com.khalouda.hotelhub.model.dto.TicketTypeRequest;
import com.khalouda.hotelhub.model.dto.TicketTypeResponse;
import com.khalouda.hotelhub.model.dto.VenueRequest;
import com.khalouda.hotelhub.model.dto.VenueResponse;
import com.khalouda.hotelhub.model.enums.BookingStatus;
import com.khalouda.hotelhub.repository.BookingRepository;
import com.khalouda.hotelhub.repository.OutboxRepository;
import com.khalouda.hotelhub.repository.RefundRepository;
import com.khalouda.hotelhub.service.BookingService;
import com.khalouda.hotelhub.service.PaymentService;
import com.khalouda.hotelhub.service.RefundService;
import com.khalouda.hotelhub.service.RescheduleService;
import com.khalouda.hotelhub.service.SeatService;
import com.khalouda.hotelhub.service.SessionService;
import com.khalouda.hotelhub.service.StockRedisService;
import com.khalouda.hotelhub.service.VenueService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Transactional
class RefundFlowTests {

    @Autowired private VenueService venueService;
    @Autowired private SessionService sessionService;
    @Autowired private SeatService seatService;
    @Autowired private BookingService bookingService;
    @Autowired private PaymentService paymentService;
    @Autowired private RefundService refundService;
    @Autowired private RescheduleService rescheduleService;
    @Autowired private StockRedisService stockRedisService;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private OutboxRepository outboxRepository;
    @Autowired private RefundRepository refundRepository;

    private SessionResponse createSession(VenueResponse venue, LocalDateTime start, int quota) {
        return sessionService.create(new SessionRequest(venue.id(), "Show", start, start.plusHours(2), quota));
    }

    @Test
    void paymentRefundAndRescheduleFlow() {
        VenueResponse venue = venueService.create(new VenueRequest("Venue", "Beijing", "Road", 100));
        SessionResponse session = createSession(venue, LocalDateTime.now().plusDays(3), 10);
        TicketTypeResponse ticket = sessionService.addTicketType(session.id(),
                new TicketTypeRequest("Standard", new BigDecimal("100.00"), 5,
                        LocalDateTime.now().minusDays(1), LocalDateTime.now().plusDays(3)));
        SeatResponse seat = seatService.addSeat(venue.id(), new SeatRequest("A", "1", "STANDARD"));
        seatService.listSessionSeats(session.id());

        String bookingKey = "book-" + UUID.randomUUID();
        BookingResponse booking = bookingService.create(1L, bookingKey,
                new BookingRequest(session.id(), ticket.id(), seat.id(), 1));
        assertEquals(4, stockRedisService.getStock(ticket.id()));

        String txn = "txn-" + UUID.randomUUID();
        PaymentResponse payment = paymentService.pay(booking.id(), "WECHAT", txn);
        assertEquals("SUCCESSFUL", payment.status());
        PaymentResponse duplicatePay = paymentService.pay(booking.id(), "WECHAT", txn);
        assertEquals(payment.id(), duplicatePay.id());
        assertEquals(BookingStatus.PAID.name(), bookingRepository.selectById(booking.id()).getStatus().name());

        String refundKey = "refund-" + UUID.randomUUID();
        RefundResponse refund = refundService.create(1L, booking.id(), refundKey,
                new RefundRequest(null, "test refund", "approval-1"));
        assertEquals("SUCCESS", refund.status());
        assertEquals(0, refund.feeAmount().compareTo(BigDecimal.ZERO));
        assertEquals(0, refund.amount().compareTo(new BigDecimal("100.00")));
        RefundResponse duplicateRefund = refundService.create(1L, booking.id(), refundKey,
                new RefundRequest(null, "test refund", "approval-1"));
        assertEquals(refund.id(), duplicateRefund.id());
        assertEquals("approval-1", refund.approvalId());
        assertEquals("approval-1", refundRepository.selectById(refund.id()).getApprovalId());
        assertEquals(BookingStatus.REFUNDED.name(), bookingRepository.selectById(booking.id()).getStatus().name());
        // 退票后库存回到可售
        assertEquals(5, stockRedisService.getStock(ticket.id()));

        // 5 小时内退票：10% 手续费
        SessionResponse nearSession = createSession(venue, LocalDateTime.now().plusHours(5), 10);
        TicketTypeResponse nearTicket = sessionService.addTicketType(nearSession.id(),
                new TicketTypeRequest("Standard", new BigDecimal("100.00"), 5, null, null));
        BookingResponse nearBooking = bookingService.create(2L, "near-book-" + UUID.randomUUID(),
                new BookingRequest(nearSession.id(), nearTicket.id(), null, 1));
        paymentService.pay(nearBooking.id(), "ALIPAY", "near-txn-" + UUID.randomUUID());
        RefundResponse nearRefund = refundService.create(2L, nearBooking.id(), "near-refund-" + UUID.randomUUID(),
                new RefundRequest(null, "near start", null));
        assertEquals(0, nearRefund.feeAmount().compareTo(new BigDecimal("10.00")));
        assertEquals(0, nearRefund.amount().compareTo(new BigDecimal("90.00")));

        // 改签
        VenueResponse venue2 = venueService.create(new VenueRequest("Venue2", "Beijing", "Road2", 100));
        SessionResponse fromSession = createSession(venue2, LocalDateTime.now().plusDays(3), 10);
        SessionResponse toSession = createSession(venue2, LocalDateTime.now().plusDays(4), 10);
        TicketTypeResponse fromTicket = sessionService.addTicketType(fromSession.id(),
                new TicketTypeRequest("Standard", new BigDecimal("50.00"), 5, null, null));
        TicketTypeResponse toTicket = sessionService.addTicketType(toSession.id(),
                new TicketTypeRequest("Standard", new BigDecimal("50.00"), 5, null, null));
        BookingResponse rescheduleBooking = bookingService.create(3L, "res-book-" + UUID.randomUUID(),
                new BookingRequest(fromSession.id(), fromTicket.id(), null, 1));
        paymentService.pay(rescheduleBooking.id(), "WECHAT", "res-txn-" + UUID.randomUUID());
        RescheduleResponse reschedule = rescheduleService.create(3L, rescheduleBooking.id(), toSession.id(),
                "reschedule-" + UUID.randomUUID());
        assertEquals("SUCCESS", reschedule.status());
        assertEquals(fromSession.id(), reschedule.fromSessionId());
        assertEquals(toSession.id(), reschedule.toSessionId());
        assertTrue(bookingRepository.selectById(rescheduleBooking.id()).getStatus() == BookingStatus.RESCHEDULED);
        assertEquals(toTicket.id(), bookingRepository.selectById(rescheduleBooking.id()).getTicketTypeId());

        assertTrue(outboxRepository.selectCount(null) > 0);
    }
}
