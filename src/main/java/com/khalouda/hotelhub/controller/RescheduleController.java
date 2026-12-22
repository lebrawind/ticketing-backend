package com.khalouda.hotelhub.controller;

import com.khalouda.hotelhub.model.dto.RescheduleRequest;
import com.khalouda.hotelhub.model.dto.RescheduleResponse;
import com.khalouda.hotelhub.model.entity.User;
import com.khalouda.hotelhub.service.RescheduleService;
import com.khalouda.hotelhub.service.UtilityService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class RescheduleController {

    private final RescheduleService rescheduleService;

    @PostMapping("/bookings/{bookingId}/reschedule")
    public RescheduleResponse reschedule(@PathVariable Long bookingId,
                                         @RequestHeader("Idempotency-Key") String idempotencyKey,
                                         @RequestBody RescheduleRequest request) {
        User user = UtilityService.getCurrentUser();
        return rescheduleService.create(user.getId(), bookingId, request.toSessionId(), idempotencyKey);
    }
}
