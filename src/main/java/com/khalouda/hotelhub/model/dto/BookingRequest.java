package com.khalouda.hotelhub.model.dto;

public record BookingRequest(Long sessionId, Long ticketTypeId, Long seatId, Integer quantity) {
}
