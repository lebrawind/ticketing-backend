package com.khalouda.hotelhub.controller;

import com.khalouda.hotelhub.model.dto.SessionRequest;
import com.khalouda.hotelhub.model.dto.SessionResponse;
import com.khalouda.hotelhub.model.dto.TicketTypeRequest;
import com.khalouda.hotelhub.model.dto.TicketTypeResponse;
import com.khalouda.hotelhub.service.SessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/sessions")
@RequiredArgsConstructor
public class SessionController {

    private final SessionService sessionService;

    @PostMapping
    public SessionResponse create(@RequestBody SessionRequest request) {
        return sessionService.create(request);
    }

    @GetMapping("/{id}")
    public SessionResponse get(@PathVariable Long id) {
        return sessionService.get(id);
    }

    @PostMapping("/{id}/ticket-types")
    public TicketTypeResponse addTicketType(@PathVariable Long id, @RequestBody TicketTypeRequest request) {
        return sessionService.addTicketType(id, request);
    }

    @GetMapping("/{id}/ticket-types")
    public List<TicketTypeResponse> ticketTypes(@PathVariable Long id) {
        return sessionService.listTicketTypes(id);
    }
}
