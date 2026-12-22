package com.khalouda.hotelhub.controller;

import com.khalouda.hotelhub.model.dto.SessionResponse;
import com.khalouda.hotelhub.model.dto.VenueRequest;
import com.khalouda.hotelhub.model.dto.VenueResponse;
import com.khalouda.hotelhub.service.SessionService;
import com.khalouda.hotelhub.service.VenueService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/venues")
@RequiredArgsConstructor
public class VenueController {

    private final VenueService venueService;
    private final SessionService sessionService;

    @PostMapping
    public VenueResponse create(@RequestBody VenueRequest request) {
        return venueService.create(request);
    }

    @GetMapping
    public List<VenueResponse> list() {
        return venueService.list();
    }

    @GetMapping("/{id}")
    public VenueResponse get(@PathVariable Long id) {
        return venueService.get(id);
    }

    @GetMapping("/{id}/sessions")
    public List<SessionResponse> sessions(@PathVariable Long id) {
        return sessionService.listByVenue(id);
    }
}
