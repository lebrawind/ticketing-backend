package com.khalouda.hotelhub.model.dto;

import java.time.LocalDateTime;

public record SessionAdminRow(
        Long id,
        Long venueId,
        String title,
        LocalDateTime startTime,
        LocalDateTime endTime,
        String status,
        Integer totalQuota,
        Integer availableQuota
) {
}