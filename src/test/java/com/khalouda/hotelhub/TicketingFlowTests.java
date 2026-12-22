package com.khalouda.hotelhub;

import com.khalouda.hotelhub.model.dto.BookingRequest;
import com.khalouda.hotelhub.model.dto.BookingResponse;
import com.khalouda.hotelhub.model.dto.SeatInventoryResponse;
import com.khalouda.hotelhub.model.dto.SeatRequest;
import com.khalouda.hotelhub.model.dto.SeatResponse;
import com.khalouda.hotelhub.model.dto.SessionRequest;
import com.khalouda.hotelhub.model.dto.SessionResponse;
import com.khalouda.hotelhub.model.dto.TicketTypeRequest;
import com.khalouda.hotelhub.model.dto.TicketTypeResponse;
import com.khalouda.hotelhub.model.dto.VenueRequest;
import com.khalouda.hotelhub.model.dto.VenueResponse;
import com.khalouda.hotelhub.repository.BookingRepository;
import com.khalouda.hotelhub.repository.TicketTypeRepository;
import com.khalouda.hotelhub.service.BookingService;
import com.khalouda.hotelhub.service.SeatService;
import com.khalouda.hotelhub.service.SessionService;
import com.khalouda.hotelhub.service.VenueService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Transactional
class TicketingFlowTests {

    @Autowired
    private VenueService venueService;
    @Autowired
    private SessionService sessionService;
    @Autowired
    private SeatService seatService;
    @Autowired
    private BookingService bookingService;
    @Autowired
    private TicketTypeRepository ticketTypeRepository;
    @Autowired
    private BookingRepository bookingRepository;

    @Test
    void venueSessionTicketSeatBookingFlow() {
        VenueResponse venue = venueService.create(new VenueRequest("Test Venue", "Beijing", "Road 1", 100));
        assertNotNull(venue.id());

        LocalDateTime start = LocalDateTime.now().plusDays(3);
        SessionResponse session = sessionService.create(
                new SessionRequest(venue.id(), "Night Show", start, start.plusHours(2), 10));
        assertNotNull(session.id());

        TicketTypeResponse ticketType = sessionService.addTicketType(session.id(),
                new TicketTypeRequest("Standard", new BigDecimal("100.00"), 5, start.minusDays(1), start));
        assertEquals(5, ticketType.remaining());

        SeatResponse seat = seatService.addSeat(venue.id(), new SeatRequest("A", "1", "STANDARD"));
        assertNotNull(seat.id());

        List<SeatInventoryResponse> seats = seatService.listSessionSeats(session.id());
        assertEquals(1, seats.size());
        assertEquals("FREE", seats.get(0).status());

        String key = "test-" + UUID.randomUUID();
        BookingResponse booking = bookingService.create(1L, key,
                new BookingRequest(session.id(), ticketType.id(), seat.id(), 1));
        assertNotNull(booking.id());
        assertEquals("PENDING", booking.status());
        assertEquals(new BigDecimal("100.00"), booking.amount());

        BookingResponse duplicate = bookingService.create(1L, key,
                new BookingRequest(session.id(), ticketType.id(), seat.id(), 1));
        assertEquals(booking.id(), duplicate.id());
        assertEquals(4, ticketTypeRepository.selectById(ticketType.id()).getRemaining());
        assertEquals("SOLD", seatService.listSessionSeats(session.id()).get(0).status());

        BookingResponse cancelled = bookingService.cancel(1L, booking.id());
        assertEquals("CANCELLED", cancelled.status());
        assertEquals("FREE", seatService.listSessionSeats(session.id()).get(0).status());
        assertTrue(bookingRepository.selectById(booking.id()).getStatus().name().equals("CANCELLED"));
    }
}
