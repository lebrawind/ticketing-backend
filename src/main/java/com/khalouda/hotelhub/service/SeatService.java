package com.khalouda.hotelhub.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.khalouda.hotelhub.model.dto.SeatInventoryResponse;
import com.khalouda.hotelhub.model.dto.SeatRequest;
import com.khalouda.hotelhub.model.dto.SeatResponse;
import com.khalouda.hotelhub.model.entity.Seat;
import com.khalouda.hotelhub.model.entity.SeatInventory;
import com.khalouda.hotelhub.model.entity.Session;
import com.khalouda.hotelhub.model.enums.SeatStatus;
import com.khalouda.hotelhub.repository.SeatInventoryRepository;
import com.khalouda.hotelhub.repository.SeatRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SeatService {

    private final SeatRepository seatRepository;
    private final SeatInventoryRepository seatInventoryRepository;
    private final VenueService venueService;
    private final SessionService sessionService;

    public SeatResponse addSeat(Long venueId, SeatRequest request) {
        venueService.require(venueId);
        Seat seat = Seat.builder()
                .venueId(venueId)
                .rowNo(request.rowNo())
                .seatNo(request.seatNo())
                .seatType(request.seatType())
                .enabled(true)
                .build();
        seatRepository.insert(seat);
        return toResponse(seat);
    }

    public List<SeatResponse> listSeats(Long venueId) {
        venueService.require(venueId);
        return seatRepository.selectList(new QueryWrapper<Seat>()
                        .eq("venue_id", venueId).orderByAsc("row_no", "seat_no"))
                .stream().map(this::toResponse).toList();
    }

    @Transactional
    public List<SeatInventoryResponse> listSessionSeats(Long sessionId) {
        Session session = sessionService.require(sessionId);
        List<Seat> seats = seatRepository.selectList(new QueryWrapper<Seat>()
                .eq("venue_id", session.getVenueId()).orderByAsc("row_no", "seat_no"));
        List<SeatInventory> inventories = seatInventoryRepository.selectList(
                new QueryWrapper<SeatInventory>().eq("session_id", sessionId));
        for (Seat seat : seats) {
            boolean exists = inventories.stream().anyMatch(i -> i.getSeatId().equals(seat.getId()));
            if (!exists) {
                SeatInventory inventory = SeatInventory.builder()
                        .sessionId(sessionId)
                        .seatId(seat.getId())
                        .status(SeatStatus.FREE)
                        .version(0)
                        .updatedAt(LocalDateTime.now())
                        .build();
                seatInventoryRepository.insert(inventory);
                inventories.add(inventory);
            }
        }
        return seats.stream().map(seat -> {
            SeatStatus status = inventories.stream()
                    .filter(i -> i.getSeatId().equals(seat.getId()))
                    .findFirst()
                    .map(SeatInventory::getStatus)
                    .orElse(SeatStatus.FREE);
            return new SeatInventoryResponse(seat.getId(), seat.getRowNo(), seat.getSeatNo(), status.name());
        }).toList();
    }

    private SeatResponse toResponse(Seat seat) {
        return new SeatResponse(seat.getId(), seat.getVenueId(), seat.getRowNo(), seat.getSeatNo(),
                seat.getSeatType(), seat.getEnabled());
    }
}
