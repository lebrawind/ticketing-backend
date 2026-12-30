package com.khalouda.hotelhub;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.khalouda.hotelhub.model.dto.AfterSaleQuoteResponse;
import com.khalouda.hotelhub.model.dto.BookingRequest;
import com.khalouda.hotelhub.model.dto.BookingResponse;
import com.khalouda.hotelhub.model.dto.RefundRequest;
import com.khalouda.hotelhub.model.dto.RefundResponse;
import com.khalouda.hotelhub.model.dto.SeatRequest;
import com.khalouda.hotelhub.model.dto.SeatResponse;
import com.khalouda.hotelhub.model.dto.SessionRequest;
import com.khalouda.hotelhub.model.dto.SessionResponse;
import com.khalouda.hotelhub.model.dto.TicketTypeRequest;
import com.khalouda.hotelhub.model.dto.TicketTypeResponse;
import com.khalouda.hotelhub.model.dto.VenueRequest;
import com.khalouda.hotelhub.model.dto.VenueResponse;
import com.khalouda.hotelhub.model.entity.Booking;
import com.khalouda.hotelhub.model.entity.Payment;
import com.khalouda.hotelhub.model.enums.BookingStatus;
import com.khalouda.hotelhub.model.enums.PaymentStatus;
import com.khalouda.hotelhub.repository.BookingRepository;
import com.khalouda.hotelhub.repository.PaymentRepository;
import com.khalouda.hotelhub.repository.SessionRepository;
import com.khalouda.hotelhub.repository.TicketTypeRepository;
import com.khalouda.hotelhub.service.BookingService;
import com.khalouda.hotelhub.service.PaymentService;
import com.khalouda.hotelhub.service.ReconciliationService;
import com.khalouda.hotelhub.service.RefundService;
import com.khalouda.hotelhub.service.RescheduleService;
import com.khalouda.hotelhub.service.SeatService;
import com.khalouda.hotelhub.service.SessionService;
import com.khalouda.hotelhub.service.StockRedisService;
import com.khalouda.hotelhub.service.VenueService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The money and inventory rules of refund / reschedule / payment, exercised at service level.
 */
@SpringBootTest
@Transactional
class AfterSaleRulesTests {

    private static final long OWNER = 11L;
    private static final long STRANGER = 12L;

    @Autowired private VenueService venueService;
    @Autowired private SessionService sessionService;
    @Autowired private SeatService seatService;
    @Autowired private BookingService bookingService;
    @Autowired private PaymentService paymentService;
    @Autowired private RefundService refundService;
    @Autowired private RescheduleService rescheduleService;
    @Autowired private ReconciliationService reconciliationService;
    @Autowired private StockRedisService stockRedisService;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private TicketTypeRepository ticketTypeRepository;
    @Autowired private SessionRepository sessionRepository;

    private VenueResponse venue() {
        return venueService.create(new VenueRequest("Venue " + UUID.randomUUID(), "Beijing", "Road", 100));
    }

    private SessionResponse session(VenueResponse venue, LocalDateTime start) {
        return sessionService.create(new SessionRequest(venue.id(), "Show", start, start.plusHours(2), 10));
    }

    private TicketTypeResponse tier(SessionResponse session, String name, String price) {
        return sessionService.addTicketType(session.id(),
                new TicketTypeRequest(name, new BigDecimal(price), 5, null, null));
    }

    private BookingResponse paidBooking(SessionResponse session, TicketTypeResponse tier, Long seatId) {
        BookingResponse booking = bookingService.create(OWNER, "book-" + UUID.randomUUID(),
                new BookingRequest(session.id(), tier.id(), seatId, 1));
        paymentService.pay(booking.id(), "WECHAT", "txn-" + UUID.randomUUID());
        return booking;
    }

    private String seatStatus(Long sessionId, Long seatId) {
        return seatService.listSessionSeats(sessionId).stream()
                .filter(s -> s.seatId().equals(seatId)).findFirst().orElseThrow().status();
    }

    private static void assertMoney(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), "expected " + expected + " but was " + actual);
    }

    @Test
    void refundIsCappedByTheRuleAmountAndPutsTheTicketBackOnSale() {
        VenueResponse venue = venue();
        SessionResponse session = session(venue, LocalDateTime.now().plusDays(3));
        TicketTypeResponse tier = tier(session, "Standard", "100.00");
        SeatResponse seat = seatService.addSeat(venue.id(), new SeatRequest("A", "1", "STANDARD"));
        seatService.listSessionSeats(session.id());
        BookingResponse booking = paidBooking(session, tier, seat.id());

        assertEquals(4, ticketTypeRepository.selectById(tier.id()).getRemaining());
        assertEquals(9, sessionRepository.selectById(session.id()).getAvailableQuota());
        assertEquals("SOLD", seatStatus(session.id(), seat.id()));

        // Asking for more than the rules allow is rejected, whoever asks.
        assertThrows(IllegalArgumentException.class, () -> refundService.create(OWNER, booking.id(),
                "r-" + UUID.randomUUID(), new RefundRequest(new BigDecimal("9999.00"), "inflate", null)));
        assertThrows(IllegalArgumentException.class, () -> refundService.create(null, booking.id(),
                "r-" + UUID.randomUUID(), new RefundRequest(new BigDecimal("100.01"), "inflate", "approval-x")));
        // Someone else's booking cannot be refunded.
        assertThrows(AccessDeniedException.class, () -> refundService.create(STRANGER, booking.id(),
                "r-" + UUID.randomUUID(), new RefundRequest(null, "not mine", null)));
        assertEquals(BookingStatus.PAID, bookingRepository.selectById(booking.id()).getStatus());

        // Asking for less than the rule amount is allowed.
        String key = "r-" + UUID.randomUUID();
        RefundResponse refund = refundService.create(OWNER, booking.id(), key,
                new RefundRequest(new BigDecimal("60.00"), "partial", "approval-1"));
        assertMoney("60.00", refund.amount());
        assertEquals(BookingStatus.REFUNDED, bookingRepository.selectById(booking.id()).getStatus());

        // Inventory is back on sale everywhere it is tracked.
        assertEquals(5, ticketTypeRepository.selectById(tier.id()).getRemaining());
        assertEquals(10, sessionRepository.selectById(session.id()).getAvailableQuota());
        assertEquals(5, stockRedisService.getStock(tier.id()));
        assertEquals("FREE", seatStatus(session.id(), seat.id()));

        // Same key replays, a new key cannot refund twice, and neither restores stock again.
        assertEquals(refund.id(), refundService.create(OWNER, booking.id(), key, null).id());
        assertThrows(IllegalStateException.class, () -> refundService.create(OWNER, booking.id(),
                "r-" + UUID.randomUUID(), null));
        assertEquals(5, ticketTypeRepository.selectById(tier.id()).getRemaining());
    }

    @Test
    void quoteFollowsTheFeeTiersTheCapAndTheRescheduleCutoff() {
        VenueResponse venue = venue();

        SessionResponse far = session(venue, LocalDateTime.now().plusDays(3));
        AfterSaleQuoteResponse free = refundService.quote(paidBooking(far, tier(far, "Standard", "100.00"), null).id());
        assertTrue(free.refundable());
        assertTrue(free.reschedulable());
        assertMoney("0.00", free.feeAmount());
        assertMoney("100.00", free.refundAmount());

        // 5 hours out: 10%, capped at 100.
        SessionResponse near = session(venue, LocalDateTime.now().plusHours(5));
        AfterSaleQuoteResponse capped = refundService.quote(paidBooking(near, tier(near, "VIP", "2000.00"), null).id());
        assertMoney("100.00", capped.feeAmount());
        assertMoney("1900.00", capped.refundAmount());
        assertTrue(capped.reschedulable());

        // 1 hour out: 30%, and too late to reschedule.
        SessionResponse soon = session(venue, LocalDateTime.now().plusHours(1));
        AfterSaleQuoteResponse late = refundService.quote(paidBooking(soon, tier(soon, "Standard", "100.00"), null).id());
        assertMoney("30.00", late.feeAmount());
        assertMoney("70.00", late.refundAmount());
        assertTrue(late.refundable());
        assertFalse(late.reschedulable());

        // An unpaid booking has nothing to refund.
        BookingResponse unpaid = bookingService.create(OWNER, "book-" + UUID.randomUUID(),
                new BookingRequest(far.id(), tier(far, "Balcony", "80.00").id(), null, 1));
        AfterSaleQuoteResponse none = refundService.quote(unpaid.id());
        assertFalse(none.refundable());
        assertFalse(none.reschedulable());
        assertMoney("0.00", none.refundAmount());
    }

    @Test
    void paymentAndTimeoutReleaseCannotBothWin() {
        VenueResponse venue = venue();
        SessionResponse session = session(venue, LocalDateTime.now().plusDays(3));
        TicketTypeResponse tier = tier(session, "Standard", "100.00");

        // Release first: the late payment is refused and nothing is recorded as paid.
        BookingResponse released = bookingService.create(OWNER, "book-" + UUID.randomUUID(),
                new BookingRequest(session.id(), tier.id(), null, 1));
        assertEquals("CANCELLED", bookingService.timeoutCancel(released.id()).status());
        assertEquals(5, ticketTypeRepository.selectById(tier.id()).getRemaining());
        assertThrows(IllegalStateException.class,
                () -> paymentService.pay(released.id(), "WECHAT", "txn-" + UUID.randomUUID()));
        assertEquals(0L, paymentRepository.selectCount(new QueryWrapper<Payment>().eq("booking_id", released.id())));

        // Payment first: the release is a no-op and the stock stays sold.
        BookingResponse paid = paidBooking(session, tier, null);
        assertEquals("PAID", bookingService.timeoutCancel(paid.id()).status());
        assertEquals(4, ticketTypeRepository.selectById(tier.id()).getRemaining());
        assertEquals(4, stockRedisService.getStock(tier.id()));
    }

    @Test
    void rescheduleMovesTierQuotaAndSeatAndRejectsWhatTheRuleForbids() {
        VenueResponse venue = venue();
        SessionResponse from = session(venue, LocalDateTime.now().plusDays(3));
        SessionResponse to = session(venue, LocalDateTime.now().plusDays(4));
        TicketTypeResponse fromTier = tier(from, "Standard", "50.00");
        TicketTypeResponse toTier = tier(to, "Standard", "50.00");
        SeatResponse seat = seatService.addSeat(venue.id(), new SeatRequest("B", "7", "STANDARD"));
        BookingResponse booking = paidBooking(from, fromTier, seat.id());

        // Another venue, no matching tier, or a different price: not a like-for-like change.
        SessionResponse elsewhere = session(venue(), LocalDateTime.now().plusDays(4));
        tier(elsewhere, "Standard", "50.00");
        SessionResponse noTier = session(venue, LocalDateTime.now().plusDays(5));
        SessionResponse pricier = session(venue, LocalDateTime.now().plusDays(6));
        tier(pricier, "Standard", "80.00");
        for (SessionResponse target : List.of(elsewhere, noTier, pricier)) {
            assertThrows(IllegalStateException.class, () -> rescheduleService.create(
                    OWNER, booking.id(), target.id(), "rs-" + UUID.randomUUID()));
        }
        assertThrows(AccessDeniedException.class, () -> rescheduleService.create(
                STRANGER, booking.id(), to.id(), "rs-" + UUID.randomUUID()));
        assertEquals(BookingStatus.PAID, bookingRepository.selectById(booking.id()).getStatus());

        rescheduleService.create(OWNER, booking.id(), to.id(), "rs-" + UUID.randomUUID());

        Booking moved = bookingRepository.selectById(booking.id());
        assertEquals(BookingStatus.RESCHEDULED, moved.getStatus());
        assertEquals(to.id(), moved.getSessionId());
        assertEquals(toTier.id(), moved.getTicketTypeId());
        assertEquals(5, ticketTypeRepository.selectById(fromTier.id()).getRemaining());
        assertEquals(4, ticketTypeRepository.selectById(toTier.id()).getRemaining());
        assertEquals(10, sessionRepository.selectById(from.id()).getAvailableQuota());
        assertEquals(9, sessionRepository.selectById(to.id()).getAvailableQuota());
        assertEquals(5, stockRedisService.getStock(fromTier.id()));
        assertEquals(4, stockRedisService.getStock(toTier.id()));
        assertEquals("FREE", seatStatus(from.id(), seat.id()));
        assertEquals("SOLD", seatStatus(to.id(), seat.id()));
    }

    @Test
    void reconciliationFlagsMoneyAndStockThatDoNotAddUp() {
        VenueResponse venue = venue();
        SessionResponse session = session(venue, LocalDateTime.now().plusDays(3));
        TicketTypeResponse tier = tier(session, "Standard", "100.00");

        // A successful payment on a booking that has been released.
        BookingResponse released = bookingService.create(OWNER, "book-" + UUID.randomUUID(),
                new BookingRequest(session.id(), tier.id(), null, 1));
        bookingService.timeoutCancel(released.id());
        LocalDateTime now = LocalDateTime.now();
        paymentRepository.insert(Payment.builder()
                .bookingId(released.id()).amount(new BigDecimal("100.00"))
                .status(PaymentStatus.SUCCESSFUL).channel("WECHAT")
                .transactionNo("txn-" + UUID.randomUUID())
                .paidAt(now).createdAt(now).updatedAt(now).build());

        // Stock handed back without a booking being closed.
        TicketTypeResponse drifted = tier(session, "VIP", "300.00");
        paidBooking(session, drifted, null);
        ticketTypeRepository.restoreRemaining(drifted.id(), 1);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> mismatches =
                (List<Map<String, Object>>) reconciliationService.report().get("mismatches");

        assertTrue(mismatches.stream().anyMatch(m -> "PAYMENT_ON_UNPAID_BOOKING".equals(m.get("type"))
                && String.valueOf(released.id()).equals(m.get("refA"))), mismatches.toString());
        assertTrue(mismatches.stream().anyMatch(m -> "TICKET_STOCK_MISMATCH".equals(m.get("type"))
                && String.valueOf(drifted.id()).equals(m.get("refA"))), mismatches.toString());
        assertTrue(mismatches.stream().noneMatch(m -> "TICKET_STOCK_MISMATCH".equals(m.get("type"))
                && String.valueOf(tier.id()).equals(m.get("refA"))), mismatches.toString());
    }
}
