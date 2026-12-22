package com.khalouda.hotelhub;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.khalouda.hotelhub.model.dto.BookingRequest;
import com.khalouda.hotelhub.model.dto.BookingResponse;
import com.khalouda.hotelhub.model.dto.SessionRequest;
import com.khalouda.hotelhub.model.dto.SessionResponse;
import com.khalouda.hotelhub.model.dto.TicketTypeRequest;
import com.khalouda.hotelhub.model.dto.TicketTypeResponse;
import com.khalouda.hotelhub.model.dto.VenueRequest;
import com.khalouda.hotelhub.model.dto.VenueResponse;
import com.khalouda.hotelhub.model.entity.Outbox;
import com.khalouda.hotelhub.repository.BookingRepository;
import com.khalouda.hotelhub.repository.ConsumeLogRepository;
import com.khalouda.hotelhub.repository.OutboxRepository;
import com.khalouda.hotelhub.service.BookingService;
import com.khalouda.hotelhub.service.SessionService;
import com.khalouda.hotelhub.service.VenueService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class OutboxMqTests {

    @Autowired private VenueService venueService;
    @Autowired private SessionService sessionService;
    @Autowired private BookingService bookingService;
    @Autowired private OutboxRepository outboxRepository;
    @Autowired private ConsumeLogRepository consumeLogRepository;
    @Autowired private BookingRepository bookingRepository;

    @Test
    void bookingEventIsPublishedAndConsumedIdempotently() throws Exception {
        VenueResponse venue = venueService.create(new VenueRequest("MQ Venue", "Beijing", "Road", 50));
        LocalDateTime start = LocalDateTime.now().plusDays(2);
        SessionResponse session = sessionService.create(new SessionRequest(venue.id(), "MQ Show", start, start.plusHours(2), 10));
        TicketTypeResponse ticket = sessionService.addTicketType(session.id(),
                new TicketTypeRequest("Standard", new BigDecimal("88.00"), 5, null, null));
        BookingResponse booking = bookingService.create(7L, "mq-book-" + UUID.randomUUID(),
                new BookingRequest(session.id(), ticket.id(), null, 1));

        Outbox outbox = null;
        long deadline = System.currentTimeMillis() + 45000;
        while (System.currentTimeMillis() < deadline) {
            List<Outbox> rows = outboxRepository.selectList(new QueryWrapper<Outbox>()
                    .eq("aggregate_id", String.valueOf(booking.id()))
                    .eq("event_type", "BOOKING_CREATED"));
            if (!rows.isEmpty()) {
                outbox = rows.get(0);
                if ("SENT".equals(outbox.getStatus().name())
                        && consumeLogRepository.selectById(String.valueOf(outbox.getId())) != null) {
                    break;
                }
            }
            Thread.sleep(500);
        }

        assertNotNull(outbox, "outbox row should exist");
        assertTrue("SENT".equals(outbox.getStatus().name()), "outbox should be sent, status=" + outbox.getStatus());
        assertNotNull(consumeLogRepository.selectById(String.valueOf(outbox.getId())),
                "consumer should record consume log for event id=" + outbox.getId());
    }
}
