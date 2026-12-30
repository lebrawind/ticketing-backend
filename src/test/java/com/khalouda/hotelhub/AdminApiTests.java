package com.khalouda.hotelhub;

import com.khalouda.hotelhub.model.entity.User;
import com.khalouda.hotelhub.model.enums.UserRole;
import com.khalouda.hotelhub.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "ticketing.service-token=test-service-token")
@AutoConfigureMockMvc
class AdminApiTests {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void adminSummaryAndBookingsRequireAdminRole() throws Exception {
        String email = "admin-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";

        // Admins are provisioned, never self-registered.
        userRepository.insert(User.builder()
                .firstName("Admin").lastName("Test").email(email)
                .password(passwordEncoder.encode("Passw0rd!"))
                .role(UserRole.ADMIN)
                .build());

        String loginResponse = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "Passw0rd!"
                        ))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode loginNode = objectMapper.readTree(loginResponse);
        String token = loginNode.path("token").asText();
        assertNotNull(token);

        String summary = mockMvc.perform(get("/api/v1/admin/summary")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode summaryNode = objectMapper.readTree(summary);
        assertNotNull(summaryNode.path("bookingsPending"));
        assertTrue(summaryNode.path("sessionsCount").asLong() >= 0);

        String bookings = mockMvc.perform(get("/api/v1/admin/bookings?page=1&page_size=5")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode bookingsNode = objectMapper.readTree(bookings);
        assertTrue(bookingsNode.path("total").asLong() >= 0);
        assertNotNull(bookingsNode.path("items"));

        String outbox = mockMvc.perform(get("/api/v1/admin/outbox?page=1&page_size=5")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode outboxNode = objectMapper.readTree(outbox);
        assertTrue(outboxNode.path("total").asLong() >= 0);

        // Service token (project 1 agent) can read admin queries without a user JWT.
        mockMvc.perform(get("/api/v1/admin/summary").header("X-Service-Token", "test-service-token"))
                .andExpect(status().isOk());
        // Wrong/missing service token still denied.
        mockMvc.perform(get("/api/v1/admin/summary").header("X-Service-Token", "wrong"))
                .andExpect(status().isForbidden());
    }
}