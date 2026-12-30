package com.khalouda.hotelhub.model.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * What the refund / reschedule rules allow for a booking right now.
 * The refund endpoint uses the same calculation, so a caller that shows this quote
 * to an approver cannot end up paying out a different amount.
 */
public record AfterSaleQuoteResponse(
        Long bookingId,
        String bookingStatus,
        BigDecimal bookingAmount,
        Long sessionId,
        LocalDateTime sessionStartTime,
        long hoursUntilStart,
        BigDecimal feeRate,
        BigDecimal feeAmount,
        BigDecimal refundAmount,
        boolean refundable,
        String refundReason,
        boolean reschedulable,
        String rescheduleReason
) {
}
