package com.khalouda.hotelhub;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.khalouda.hotelhub.model.dto.BookingRequest;
import com.khalouda.hotelhub.model.dto.BookingResponse;
import com.khalouda.hotelhub.model.dto.RefundRequest;
import com.khalouda.hotelhub.model.dto.SessionRequest;
import com.khalouda.hotelhub.model.dto.SessionResponse;
import com.khalouda.hotelhub.model.dto.TicketTypeRequest;
import com.khalouda.hotelhub.model.dto.TicketTypeResponse;
import com.khalouda.hotelhub.model.dto.VenueRequest;
import com.khalouda.hotelhub.model.dto.VenueResponse;
import com.khalouda.hotelhub.model.entity.Payment;
import com.khalouda.hotelhub.model.entity.Refund;
import com.khalouda.hotelhub.model.enums.BookingStatus;
import com.khalouda.hotelhub.repository.BookingRepository;
import com.khalouda.hotelhub.repository.PaymentRepository;
import com.khalouda.hotelhub.repository.RefundRepository;
import com.khalouda.hotelhub.repository.SessionRepository;
import com.khalouda.hotelhub.repository.TicketTypeRepository;
import com.khalouda.hotelhub.service.BookingService;
import com.khalouda.hotelhub.service.PaymentService;
import com.khalouda.hotelhub.service.ReconciliationService;
import com.khalouda.hotelhub.service.RefundService;
import com.khalouda.hotelhub.service.SessionService;
import com.khalouda.hotelhub.service.StockRedisService;
import com.khalouda.hotelhub.service.VenueService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Real threads, real commits (no test transaction): the races the status compare-and-set
 * is there to settle.
 */
@SpringBootTest
class ConcurrencyTests {

    private static final long OWNER = 21L;

    @Autowired private VenueService venueService;
    @Autowired private SessionService sessionService;
    @Autowired private BookingService bookingService;
    @Autowired private PaymentService paymentService;
    @Autowired private RefundService refundService;
    @Autowired private ReconciliationService reconciliationService;
    @Autowired private StockRedisService stockRedisService;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private RefundRepository refundRepository;
    @Autowired private TicketTypeRepository ticketTypeRepository;
    @Autowired private SessionRepository sessionRepository;

    private TicketTypeResponse tierWithQuota(int quota) {
        VenueResponse venue = venueService.create(new VenueRequest("Race Venue", "Beijing", "Road", quota));
        LocalDateTime start = LocalDateTime.now().plusDays(3);
        SessionResponse session = sessionService.create(
                new SessionRequest(venue.id(), "Race Show", start, start.plusHours(2), quota));
        return sessionService.addTicketType(session.id(),
                new TicketTypeRequest("Standard", new BigDecimal("100.00"), quota, null, null));
    }

    private BookingResponse book(TicketTypeResponse tier) {
        return bookingService.create(OWNER, "race-" + UUID.randomUUID(),
                new BookingRequest(tier.sessionId(), tier.id(), null, 1));
    }

    /** Runs the task, reporting whether it completed or was refused with a state conflict. */
    private static Callable<Boolean> attempt(CyclicBarrier barrier, Runnable task) {
        return () -> {
            barrier.await(10, TimeUnit.SECONDS);
            try {
                task.run();
                return true;
            } catch (IllegalStateException refused) {
                return false;
            }
        };
    }

    @Test
    void paymentRacingTheTimeoutReleaseNeverLeavesPaidMoneyOnAReleasedBooking() throws Exception {
        int bookings = 40;
        TicketTypeResponse tier = tierWithQuota(bookings);
        List<BookingResponse> created = new ArrayList<>();
        for (int i = 0; i < bookings; i++) {
            created.add(book(tier));
        }
        assertEquals(0, ticketTypeRepository.selectById(tier.id()).getRemaining());

        ExecutorService pool = Executors.newFixedThreadPool(16);
        try {
            List<Future<Boolean>> futures = new ArrayList<>();
            for (BookingResponse booking : created) {
                CyclicBarrier barrier = new CyclicBarrier(2);
                futures.add(pool.submit(attempt(barrier,
                        () -> paymentService.pay(booking.id(), "WECHAT", "race-txn-" + UUID.randomUUID()))));
                futures.add(pool.submit(attempt(barrier, () -> bookingService.timeoutCancel(booking.id()))));
            }
            for (Future<Boolean> future : futures) {
                future.get(60, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        int paid = 0;
        for (BookingResponse booking : created) {
            BookingStatus status = bookingRepository.selectById(booking.id()).getStatus();
            long payments = paymentRepository.selectCount(new QueryWrapper<Payment>().eq("booking_id", booking.id()));
            if (status == BookingStatus.PAID) {
                paid++;
                assertEquals(1L, payments, "paid booking " + booking.id() + " must have exactly one payment");
            } else {
                assertEquals(BookingStatus.CANCELLED, status);
                assertEquals(0L, payments, "released booking " + booking.id() + " must have no payment");
            }
        }
        // Every released booking gave its ticket back exactly once; every paid one kept it.
        int expectedRemaining = bookings - paid;
        assertEquals(expectedRemaining, ticketTypeRepository.selectById(tier.id()).getRemaining());
        assertEquals(expectedRemaining, sessionRepository.selectById(tier.sessionId()).getAvailableQuota());
        assertEquals(expectedRemaining, stockRedisService.getStock(tier.id()));
        assertNoMismatchFor(created, tier);
    }

    @Test
    void concurrentRefundsOfOneBookingPayOutOnceAndRestoreStockOnce() throws Exception {
        int attempts = 12;
        TicketTypeResponse tier = tierWithQuota(5);
        BookingResponse booking = book(tier);
        paymentService.pay(booking.id(), "WECHAT", "race-txn-" + UUID.randomUUID());
        assertEquals(4, ticketTypeRepository.selectById(tier.id()).getRemaining());

        ExecutorService pool = Executors.newFixedThreadPool(attempts);
        int succeeded = 0;
        try {
            CyclicBarrier barrier = new CyclicBarrier(attempts);
            List<Future<Boolean>> futures = new ArrayList<>();
            for (int i = 0; i < attempts; i++) {
                futures.add(pool.submit(attempt(barrier, () -> refundService.create(OWNER, booking.id(),
                        "race-refund-" + UUID.randomUUID(), new RefundRequest(null, "race", null)))));
            }
            for (Future<Boolean> future : futures) {
                if (future.get(60, TimeUnit.SECONDS)) {
                    succeeded++;
                }
            }
        } finally {
            pool.shutdownNow();
        }

        assertEquals(1, succeeded, "exactly one of the concurrent refunds may succeed");
        assertEquals(1L, refundRepository.selectCount(new QueryWrapper<Refund>().eq("booking_id", booking.id())));
        assertEquals(BookingStatus.REFUNDED, bookingRepository.selectById(booking.id()).getStatus());
        assertEquals(5, ticketTypeRepository.selectById(tier.id()).getRemaining());
        assertEquals(5, stockRedisService.getStock(tier.id()));
        assertNoMismatchFor(List.of(booking), tier);
    }

    private void assertNoMismatchFor(List<BookingResponse> bookings, TicketTypeResponse tier) {
        Set<String> bookingIds = bookings.stream().map(b -> String.valueOf(b.id())).collect(Collectors.toSet());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> mismatches =
                (List<Map<String, Object>>) reconciliationService.report().get("mismatches");
        List<Map<String, Object>> ours = mismatches.stream()
                .filter(m -> "TICKET_STOCK_MISMATCH".equals(m.get("type"))
                        ? String.valueOf(tier.id()).equals(m.get("refA"))
                        : bookingIds.contains(String.valueOf(m.get("refA"))))
                .toList();
        assertTrue(ours.isEmpty(), "reconciliation found: " + ours);
    }
}
