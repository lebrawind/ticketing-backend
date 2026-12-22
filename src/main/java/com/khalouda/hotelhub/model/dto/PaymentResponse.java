package com.khalouda.hotelhub.model.dto;

import java.math.BigDecimal;

public record PaymentResponse(Long id, Long bookingId, BigDecimal amount, String status, String transactionNo) {
}
