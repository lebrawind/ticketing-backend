package com.khalouda.hotelhub;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.khalouda.hotelhub.model.dto.SessionRequest;
import com.khalouda.hotelhub.model.dto.SessionResponse;
import com.khalouda.hotelhub.model.dto.TicketTypeRequest;
import com.khalouda.hotelhub.model.dto.TicketTypeResponse;
import com.khalouda.hotelhub.model.dto.VenueRequest;
import com.khalouda.hotelhub.model.dto.VenueResponse;
import com.khalouda.hotelhub.service.SessionService;
import com.khalouda.hotelhub.service.VenueService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Who may do what over HTTP: self-registration, booking ownership, and the service token
 * acting on behalf of a user (the path the agent platform uses).
 */
@SpringBootTest(properties = "ticketing.service-token=test-service-token")
@AutoConfigureMockMvc
class AccessControlApiTests {

    private static final String SERVICE_TOKEN = "test-service-token";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private VenueService venueService;
    @Autowired private SessionService sessionService;

    private record Account(long id, String token) {
    }

    private Account register(String requestedRole) throws Exception {
        String email = "user-" + UUID.randomUUID().toString().substring(0, 12) + "@example.com";
        String body = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "firstName", "Test", "lastName", "User", "email", email,
                                "password", "Passw0rd!", "city", "Beijing", "role", requestedRole))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode node = objectMapper.readTree(body);
        assertEquals("GUEST", node.path("role").asText(), "self-registration must always produce a GUEST");
        return new Account(node.path("userId").asLong(), node.path("token").asText());
    }

    private static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, Account account) {
        return request.header("Authorization", "Bearer " + account.token());
    }

    private static MockHttpServletRequestBuilder asService(MockHttpServletRequestBuilder request, Long onBehalfOf) {
        request.header("X-Service-Token", SERVICE_TOKEN);
        return onBehalfOf == null ? request : request.header("X-On-Behalf-Of", String.valueOf(onBehalfOf));
    }

    private JsonNode json(MockHttpServletRequestBuilder request, int expectedStatus) throws Exception {
        String body = mockMvc.perform(request)
                .andExpect(status().is(expectedStatus))
                .andReturn().getResponse().getContentAsString();
        return body.isBlank() ? objectMapper.createObjectNode() : objectMapper.readTree(body);
    }

    private MockHttpServletRequestBuilder refund(long bookingId, String key, Map<String, Object> body) throws Exception {
        return post("/api/v1/bookings/" + bookingId + "/refund")
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
    }

    @Test
    void registeringAsAdminYieldsAnOrdinaryUser() throws Exception {
        Account account = register("ADMIN");

        mockMvc.perform(as(get("/api/v1/admin/summary"), account)).andExpect(status().isForbidden());
        mockMvc.perform(as(post("/api/v1/venues"), account)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"x\",\"city\":\"x\",\"address\":\"x\",\"capacity\":1}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void bookingsAreVisibleAndChangeableOnlyByTheirOwner() throws Exception {
        VenueResponse venue = venueService.create(new VenueRequest("Venue", "Beijing", "Road", 100));
        LocalDateTime start = LocalDateTime.now().plusDays(3);
        SessionResponse session = sessionService.create(
                new SessionRequest(venue.id(), "Show", start, start.plusHours(2), 10));
        TicketTypeResponse tier = sessionService.addTicketType(session.id(),
                new TicketTypeRequest("Standard", new BigDecimal("100.00"), 5, null, null));

        Account owner = register("GUEST");
        Account stranger = register("GUEST");

        long bookingId = json(as(post("/api/v1/bookings"), owner)
                .header("Idempotency-Key", "book-" + UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "sessionId", session.id(), "ticketTypeId", tier.id(), "quantity", 1))), 200)
                .path("id").asLong();
        String bookingPath = "/api/v1/bookings/" + bookingId;
        String payment = objectMapper.writeValueAsString(Map.of(
                "bookingId", bookingId, "channel", "WECHAT", "transactionNo", "txn-" + UUID.randomUUID()));

        // Paying for, reading or quoting someone else's booking is refused.
        mockMvc.perform(as(post("/api/v1/payments/notify"), stranger)
                .contentType(MediaType.APPLICATION_JSON).content(payment)).andExpect(status().isForbidden());
        mockMvc.perform(as(post("/api/v1/payments/notify"), owner)
                .contentType(MediaType.APPLICATION_JSON).content(payment)).andExpect(status().isOk());
        mockMvc.perform(as(get(bookingPath), stranger)).andExpect(status().isForbidden());
        mockMvc.perform(as(get(bookingPath + "/payment"), stranger)).andExpect(status().isForbidden());
        mockMvc.perform(as(get(bookingPath + "/after-sale-quote"), stranger)).andExpect(status().isForbidden());
        mockMvc.perform(as(get(bookingPath), owner)).andExpect(status().isOk());
        mockMvc.perform(get(bookingPath)).andExpect(status().isForbidden());
        mockMvc.perform(as(get("/api/v1/bookings/999999999"), owner)).andExpect(status().isNotFound());

        // The service token reads freely, but is confined to the user it says it acts for.
        mockMvc.perform(asService(get(bookingPath), null)).andExpect(status().isOk());
        mockMvc.perform(asService(get(bookingPath), owner.id())).andExpect(status().isOk());
        mockMvc.perform(asService(get(bookingPath), stranger.id())).andExpect(status().isForbidden());
        mockMvc.perform(get(bookingPath).header("X-Service-Token", "wrong")).andExpect(status().isForbidden());

        JsonNode quote = json(asService(get(bookingPath + "/after-sale-quote"), owner.id()), 200);
        assertTrue(quote.path("refundable").asBoolean());
        assertTrue(quote.path("reschedulable").asBoolean());
        assertEquals(0, new BigDecimal("100.00").compareTo(quote.path("refundAmount").decimalValue()));
        assertEquals(0, BigDecimal.ZERO.compareTo(quote.path("feeAmount").decimalValue()));

        // Refunds: a service must say whose booking it is, cannot use another user's, cannot exceed the quote.
        String key = "refund-" + UUID.randomUUID();
        mockMvc.perform(post(bookingPath + "/refund").header("X-Service-Token", SERVICE_TOKEN))
                .andExpect(status().isBadRequest()); // no Idempotency-Key
        mockMvc.perform(asService(refund(bookingId, key, Map.of("reason", "x")), null))
                .andExpect(status().isBadRequest());
        mockMvc.perform(asService(refund(bookingId, key, Map.of("reason", "x")), stranger.id()))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(refund(bookingId, key, Map.of("reason", "x")), stranger))
                .andExpect(status().isForbidden());
        mockMvc.perform(asService(refund(bookingId, key, Map.of("reason", "x", "amount", 9999)), owner.id()))
                .andExpect(status().isBadRequest());

        JsonNode refund = json(asService(
                refund(bookingId, key, Map.of("reason", "changed plans", "approvalId", "approval-1")), owner.id()), 200);
        assertEquals(0, new BigDecimal("100.00").compareTo(refund.path("amount").decimalValue()));
        JsonNode replay = json(asService(refund(bookingId, key, Map.of("reason", "retry")), owner.id()), 200);
        assertEquals(refund.path("id").asLong(), replay.path("id").asLong());

        String refundPath = "/api/v1/refunds/" + refund.path("id").asLong();
        mockMvc.perform(as(get(refundPath), stranger)).andExpect(status().isForbidden());
        mockMvc.perform(as(get(refundPath), owner)).andExpect(status().isOk());
        assertEquals("REFUNDED", json(as(get(bookingPath), owner), 200).path("status").asText());
    }
}
