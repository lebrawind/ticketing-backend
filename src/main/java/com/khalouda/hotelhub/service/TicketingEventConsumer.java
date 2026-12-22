package com.khalouda.hotelhub.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.khalouda.hotelhub.model.entity.ConsumeLog;
import com.khalouda.hotelhub.repository.ConsumeLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
@RocketMQMessageListener(topic = OutboxPublisher.TOPIC, consumerGroup = "ticketing-consumer")
@RequiredArgsConstructor
@Slf4j
public class TicketingEventConsumer implements RocketMQListener<String> {

    private final ConsumeLogRepository consumeLogRepository;
    private final ObjectMapper objectMapper;

    @Override
    public void onMessage(String message) {
        try {
            JsonNode node = objectMapper.readTree(message);
            String eventId = node.path("eventId").asText("");
            String eventType = node.path("eventType").asText("");
            if (eventId.isBlank()) {
                log.warn("[MQ] missing eventId, ignore message");
                return;
            }
            try {
                consumeLogRepository.insert(ConsumeLog.builder()
                        .messageKey(eventId)
                        .consumedAt(LocalDateTime.now())
                        .build());
            } catch (DuplicateKeyException e) {
                log.info("[MQ] duplicate event ignored: {}", eventId);
                return;
            }
            log.info("[MQ] consumed event id={} type={} aggregate={}:{}",
                    eventId, eventType,
                    node.path("aggregateType").asText(),
                    node.path("aggregateId").asText());
        } catch (Exception e) {
            log.error("[MQ] consume failed", e);
            throw new RuntimeException("consume failed, trigger retry", e);
        }
    }
}
