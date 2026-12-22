package com.khalouda.hotelhub.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.khalouda.hotelhub.model.entity.Outbox;
import com.khalouda.hotelhub.model.enums.OutboxStatus;
import com.khalouda.hotelhub.repository.OutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
@Slf4j
public class OutboxPublisher {

    public static final String TOPIC = "ticketing-events";

    private final OutboxRepository outboxRepository;
    private final RocketMQTemplate rocketMQTemplate;
    private final ObjectMapper objectMapper;

    @Scheduled(fixedDelay = 2000)
    public void publishPending() {
        try {
            LocalDateTime now = LocalDateTime.now();
            List<Outbox> rows = outboxRepository.selectList(new QueryWrapper<Outbox>()
                    .in("status", List.of("NEW", "FAILED"))
                    .and(w -> w.isNull("next_retry_at").or().le("next_retry_at", now))
                    .orderByAsc("id")
                    .last("LIMIT 20"));
            for (Outbox row : rows) {
                publishOne(row, now);
            }
        } catch (Exception e) {
            log.warn("[outbox] publish scan failed: {}", e.getMessage());
        }
    }

    private void publishOne(Outbox row, LocalDateTime now) {
        try {
            JsonNode payload = row.getPayload() == null ? null : objectMapper.readTree(row.getPayload());
            Map<String, Object> message = new LinkedHashMap<>();
            message.put("eventId", String.valueOf(row.getId()));
            message.put("eventType", row.getEventType());
            message.put("aggregateType", row.getAggregateType());
            message.put("aggregateId", row.getAggregateId());
            message.put("payload", payload);
            rocketMQTemplate.syncSend(TOPIC, objectMapper.writeValueAsString(message));
            row.setStatus(OutboxStatus.SENT);
            row.setUpdatedAt(now);
            outboxRepository.updateById(row);
            log.info("[outbox] sent event id={} type={}", row.getId(), row.getEventType());
        } catch (Exception e) {
            int retries = (row.getRetryCount() == null ? 0 : row.getRetryCount()) + 1;
            row.setRetryCount(retries);
            row.setStatus(OutboxStatus.FAILED);
            row.setNextRetryAt(now.plusSeconds(Math.min(60, 5L * retries)));
            row.setUpdatedAt(now);
            outboxRepository.updateById(row);
            log.warn("[outbox] send failed id={} retry={} err={}", row.getId(), retries, e.getMessage());
        }
    }
}
