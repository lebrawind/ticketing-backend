package com.khalouda.hotelhub.model.dto;

import java.time.LocalDateTime;

public record SessionRequest(
        Long venueId,
        String title,
        LocalDateTime startTime,
        LocalDateTime endTime,
        Integer totalQuota
) {
}
