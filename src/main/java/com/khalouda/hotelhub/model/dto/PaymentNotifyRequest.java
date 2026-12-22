package com.khalouda.hotelhub.model.dto;

public record PaymentNotifyRequest(Long bookingId, String channel, String transactionNo) {
}
