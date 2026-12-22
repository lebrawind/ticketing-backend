package com.khalouda.hotelhub.model.dto;

public record SeatResponse(Long id, Long venueId, String rowNo, String seatNo, String seatType, Boolean enabled) {
}
