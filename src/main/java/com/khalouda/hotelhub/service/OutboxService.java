package com.khalouda.hotelhub.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.khalouda.hotelhub.model.entity.Outbox;
import com.khalouda.hotelhub.model.enums.OutboxStatus;
import com.khalouda.hotelhub.repository.OutboxRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class OutboxService {

    private final OutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public void enqueue(String aggregateType, String aggregateId, String eventType, Map<String, Object> payload) {
        try {
            Outbox outbox = Outbox.builder()
                    .aggregateType(aggregateType)
                    .aggregateId(aggregateId)
                    .eventType(eventType)
                    .payload(objectMapper.writeValueAsString(payload))
                    .status(OutboxStatus.NEW)
                    .retryCount(0)
                    .createdAt(LocalDateTime.now())
                    .updatedAt(LocalDateTime.now())
                    .build();
            outboxRepository.insert(outbox);
        } catch (Exception e) {
            throw new IllegalStateException("failed to enqueue outbox event: " + eventType, e);
        }
    }
}
