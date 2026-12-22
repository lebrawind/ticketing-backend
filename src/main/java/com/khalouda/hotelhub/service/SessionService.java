package com.khalouda.hotelhub.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.khalouda.hotelhub.model.dto.SessionRequest;
import com.khalouda.hotelhub.model.dto.SessionResponse;
import com.khalouda.hotelhub.model.dto.TicketTypeRequest;
import com.khalouda.hotelhub.model.dto.TicketTypeResponse;
import com.khalouda.hotelhub.model.entity.Session;
import com.khalouda.hotelhub.model.entity.TicketType;
import com.khalouda.hotelhub.repository.SessionRepository;
import com.khalouda.hotelhub.repository.TicketTypeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SessionService {

    private final SessionRepository sessionRepository;
    private final TicketTypeRepository ticketTypeRepository;
    private final VenueService venueService;
    private final StockRedisService stockRedisService;

    public SessionResponse create(SessionRequest request) {
        venueService.require(request.venueId());
        Session session = Session.builder()
                .venueId(request.venueId())
                .title(request.title())
                .startTime(request.startTime())
                .endTime(request.endTime())
                .status("ON_SALE")
                .totalQuota(request.totalQuota())
                .availableQuota(request.totalQuota())
                .version(0)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
        sessionRepository.insert(session);
        return toResponse(session);
    }

    public SessionResponse get(Long id) {
        Session session = require(id);
        return toResponse(session);
    }

    public List<SessionResponse> listByVenue(Long venueId) {
        venueService.require(venueId);
        return sessionRepository.selectList(new QueryWrapper<Session>()
                        .eq("venue_id", venueId).orderByAsc("start_time"))
                .stream().map(this::toResponse).toList();
    }

    public TicketTypeResponse addTicketType(Long sessionId, TicketTypeRequest request) {
        require(sessionId);
        TicketType ticketType = TicketType.builder()
                .sessionId(sessionId)
                .name(request.name())
                .price(request.price())
                .quota(request.quota())
                .remaining(request.quota())
                .saleStart(request.saleStart())
                .saleEnd(request.saleEnd())
                .status("ON_SALE")
                .version(0)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
        ticketTypeRepository.insert(ticketType);
        stockRedisService.initStock(ticketType.getId(), ticketType.getRemaining());
        return toResponse(ticketType);
    }

    public List<TicketTypeResponse> listTicketTypes(Long sessionId) {
        require(sessionId);
        return ticketTypeRepository.selectList(new QueryWrapper<TicketType>()
                        .eq("session_id", sessionId).orderByAsc("id"))
                .stream().map(this::toResponse).toList();
    }

    public Session require(Long id) {
        Session session = sessionRepository.selectById(id);
        if (session == null) {
            throw new IllegalArgumentException("session not found: " + id);
        }
        return session;
    }

    private SessionResponse toResponse(Session session) {
        List<TicketTypeResponse> ticketTypes = ticketTypeRepository.selectList(
                        new QueryWrapper<TicketType>().eq("session_id", session.getId()).orderByAsc("id"))
                .stream().map(this::toResponse).toList();
        return new SessionResponse(session.getId(), session.getVenueId(), session.getTitle(),
                session.getStartTime(), session.getEndTime(), session.getStatus(),
                session.getTotalQuota(), session.getAvailableQuota(), ticketTypes);
    }

    private TicketTypeResponse toResponse(TicketType ticketType) {
        return new TicketTypeResponse(ticketType.getId(), ticketType.getSessionId(), ticketType.getName(),
                ticketType.getPrice(), ticketType.getQuota(), ticketType.getRemaining(),
                ticketType.getSaleStart(), ticketType.getSaleEnd(), ticketType.getStatus());
    }
}
