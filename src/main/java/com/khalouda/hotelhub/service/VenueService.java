package com.khalouda.hotelhub.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.khalouda.hotelhub.model.dto.VenueRequest;
import com.khalouda.hotelhub.model.dto.VenueResponse;
import com.khalouda.hotelhub.model.entity.Venue;
import com.khalouda.hotelhub.repository.VenueRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class VenueService {

    private final VenueRepository venueRepository;

    public VenueResponse create(VenueRequest request) {
        Venue venue = Venue.builder()
                .name(request.name())
                .city(request.city())
                .address(request.address())
                .capacity(request.capacity())
                .status("ACTIVE")
                .version(0)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
        venueRepository.insert(venue);
        return toResponse(venue);
    }

    public List<VenueResponse> list() {
        return venueRepository.selectList(new QueryWrapper<Venue>().orderByAsc("id"))
                .stream().map(this::toResponse).toList();
    }

    public VenueResponse get(Long id) {
        return toResponse(require(id));
    }

    public Venue require(Long id) {
        Venue venue = venueRepository.selectById(id);
        if (venue == null) {
            throw new IllegalArgumentException("venue not found: " + id);
        }
        return venue;
    }

    public VenueResponse toResponse(Venue venue) {
        return new VenueResponse(venue.getId(), venue.getName(), venue.getCity(), venue.getAddress(),
                venue.getCapacity(), venue.getStatus());
    }
}
