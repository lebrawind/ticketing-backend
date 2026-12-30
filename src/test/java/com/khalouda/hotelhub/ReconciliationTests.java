package com.khalouda.hotelhub;

import com.khalouda.hotelhub.model.dto.BookingRequest;
import com.khalouda.hotelhub.model.dto.BookingResponse;
import com.khalouda.hotelhub.model.dto.SessionRequest;
import com.khalouda.hotelhub.model.dto.SessionResponse;
import com.khalouda.hotelhub.model.dto.TicketTypeRequest;
import com.khalouda.hotelhub.model.dto.TicketTypeResponse;
import com.khalouda.hotelhub.model.dto.VenueRequest;
import com.khalouda.hotelhub.model.dto.VenueResponse;
import com.khalouda.hotelhub.model.entity.Booking;
import com.khalouda.hotelhub.repository.BookingRepository;
import com.khalouda.hotelhub.repository.PaymentRepository;
import com.khalouda.hotelhub.service.BookingService;
import com.khalouda.hotelhub.service.PaymentService;
import com.khalouda.hotelhub.service.ReconciliationService;
import com.khalouda.hotelhub.service.SessionService;
import com.khalouda.hotelhub.service.VenueService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Transactional
class ReconciliationTests {

    @Autowired private VenueService venueService;
    @Autowired private SessionService sessionService;
    @Autowired private BookingService bookingService;
    @Autowired private PaymentService paymentService;
    @Autowired private ReconciliationService reconciliationService;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private PaymentRepository paymentRepository;

    @Test
    void healthyFlowReportsNoMismatches() {
        VenueResponse venue = venueService.create(new VenueRequest("Venue", "Beijing", "Road", 50));
        SessionResponse session = sessionService.create(new SessionRequest(
                venue.id(), "Show", LocalDateTime.now().plusDays(3), LocalDateTime.now().plusDays(3).plusHours(2), 10));
        TicketTypeResponse ticket = sessionService.addTicketType(session.id(),
                new TicketTypeRequest("Standard", new BigDecimal("50.00"), 5, null, null));
        BookingResponse booking = bookingService.create(1L, "recon-" + UUID.randomUUID(),
                new BookingRequest(session.id(), ticket.id(), null, 1));
        paymentService.pay(booking.id(), "WECHAT", "txn-" + UUID.randomUUID());

        Map<String, Object> report = reconciliationService.report();

        // The report covers the whole database; only this test's own rows are asserted on.
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> mismatches = (List<Map<String, Object>>) report.get("mismatches");
        assertTrue(mismatches.stream().noneMatch(m ->
                (String.valueOf(booking.id()).equals(m.get("refA")) && !"TICKET_STOCK_MISMATCH".equals(m.get("type")))
                        || ("TICKET_STOCK_MISMATCH".equals(m.get("type"))
                        && String.valueOf(ticket.id()).equals(m.get("refA")))),
                "unexpected mismatches: " + mismatches);
    }

    @Test
    void detectsPaidBookingWithoutPayment() {
        VenueResponse venue = venueService.create(new VenueRequest("Venue", "Beijing", "Road", 50));
        SessionResponse session = sessionService.create(new SessionRequest(
                venue.id(), "Show", LocalDateTime.now().plusDays(3), LocalDateTime.now().plusDays(3).plusHours(2), 10));
        TicketTypeResponse ticket = sessionService.addTicketType(session.id(),
                new TicketTypeRequest("Standard", new BigDecimal("50.00"), 5, null, null));
        BookingResponse booking = bookingService.create(1L, "recon-" + UUID.randomUUID(),
                new BookingRequest(session.id(), ticket.id(), null, 1));

        // Simulate inconsistency: booking says PAID but its payment rows are gone.
        paymentRepository.delete(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<com.khalouda.hotelhub.model.entity.Payment>()
                .eq("booking_id", booking.id()));
        // Force status update bypassing the PENDING-only guard in BookingService.
        Booking persisted = bookingRepository.selectById(booking.id());
        persisted.setStatus(com.khalouda.hotelhub.model.enums.BookingStatus.PAID);
        bookingRepository.updateById(persisted);

        Map<String, Object> report = reconciliationService.report();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> mismatches = (List<Map<String, Object>>) report.get("mismatches");

        assertTrue(mismatches.stream()
                .anyMatch(m -> "PAID_BOOKING_WITHOUT_PAYMENT".equals(m.get("type"))
                        && String.valueOf(booking.id()).equals(m.get("refA"))));
    }
}