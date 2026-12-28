package com.khalouda.hotelhub.model.dto;

import java.time.LocalDateTime;

public record OutboxAdminRow(
        Long id,
        String aggregateType,
        String aggregateId,
        String eventType,
        String status,
        Integer retryCount,
        LocalDateTime nextRetryAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}