package com.khalouda.hotelhub.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.khalouda.hotelhub.model.entity.Booking;
import com.khalouda.hotelhub.repository.BookingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class BookingTimeoutScheduler {

    private final BookingRepository bookingRepository;
    private final BookingService bookingService;

    @Scheduled(fixedDelay = 30000)
    public void releaseExpiredBookings() {
        try {
            List<Booking> expired = bookingRepository.selectList(new QueryWrapper<Booking>()
                    .eq("status", "PENDING")
                    .lt("expire_at", LocalDateTime.now())
                    .last("LIMIT 50"));
            for (Booking booking : expired) {
                bookingService.timeoutCancel(booking.getId());
            }
        } catch (Exception e) {
            log.warn("[timeout] scan failed: {}", e.getMessage());
        }
    }
}
