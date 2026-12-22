package com.khalouda.hotelhub.controller;

import com.khalouda.hotelhub.model.dto.SeatInventoryResponse;
import com.khalouda.hotelhub.model.dto.SeatRequest;
import com.khalouda.hotelhub.model.dto.SeatResponse;
import com.khalouda.hotelhub.service.SeatService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class SeatController {

    private final SeatService seatService;

    @PostMapping("/venues/{venueId}/seats")
    public SeatResponse addSeat(@PathVariable Long venueId, @RequestBody SeatRequest request) {
        return seatService.addSeat(venueId, request);
    }

    @GetMapping("/venues/{venueId}/seats")
    public List<SeatResponse> listSeats(@PathVariable Long venueId) {
        return seatService.listSeats(venueId);
    }

    @GetMapping("/sessions/{sessionId}/seats")
    public List<SeatInventoryResponse> listSessionSeats(@PathVariable Long sessionId) {
        return seatService.listSessionSeats(sessionId);
    }
}
