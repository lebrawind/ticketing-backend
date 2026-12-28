package com.khalouda.hotelhub.model.dto;

public record AdminSummaryResponse(
        long bookingsPending,
        long bookingsPaid,
        long bookingsCancelled,
        long bookingsRefunded,
        long bookingsRescheduled,
        long paymentsSuccessful,
        long refundsCount,
        long sessionsCount,
        long outboxNew,
        long outboxSent,
        long outboxFailed
) {
}