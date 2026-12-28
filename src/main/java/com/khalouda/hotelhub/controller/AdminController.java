package com.khalouda.hotelhub.controller;

import com.khalouda.hotelhub.model.dto.AdminSummaryResponse;
import com.khalouda.hotelhub.model.dto.BookingAdminRow;
import com.khalouda.hotelhub.model.dto.OutboxAdminRow;
import com.khalouda.hotelhub.model.dto.RefundAdminRow;
import com.khalouda.hotelhub.model.dto.SessionAdminRow;
import com.khalouda.hotelhub.service.AdminService;
import com.khalouda.hotelhub.service.ReconciliationService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;
    private final ReconciliationService reconciliationService;

    @GetMapping("/summary")
    public AdminSummaryResponse summary() {
        return adminService.summary();
    }

    @GetMapping("/reconciliation")
    public Map<String, Object> reconciliation() {
        return reconciliationService.report();
    }

    @GetMapping("/bookings")
    public Map<String, Object> bookings(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int page_size
    ) {
        page = Math.max(page, 1);
        page_size = Math.min(Math.max(page_size, 1), 100);
        List<BookingAdminRow> items = adminService.listBookings(status, page, page_size);
        long total = adminService.countBookings(status);
        return pageResult(items, total, page, page_size);
    }

    @GetMapping("/refunds")
    public Map<String, Object> refunds(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int page_size
    ) {
        page = Math.max(page, 1);
        page_size = Math.min(Math.max(page_size, 1), 100);
        List<RefundAdminRow> items = adminService.listRefunds(page, page_size);
        long total = adminService.countRefunds();
        return pageResult(items, total, page, page_size);
    }

    @GetMapping("/outbox")
    public Map<String, Object> outbox(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int page_size
    ) {
        page = Math.max(page, 1);
        page_size = Math.min(Math.max(page_size, 1), 100);
        List<OutboxAdminRow> items = adminService.listOutbox(status, page, page_size);
        long total = adminService.countOutbox(status);
        return pageResult(items, total, page, page_size);
    }

    @GetMapping("/sessions")
    public Map<String, Object> sessions(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int page_size
    ) {
        page = Math.max(page, 1);
        page_size = Math.min(Math.max(page_size, 1), 100);
        List<SessionAdminRow> items = adminService.listSessions(page, page_size);
        long total = adminService.countSessions();
        return pageResult(items, total, page, page_size);
    }

    private Map<String, Object> pageResult(List<?> items, long total, int page, int pageSize) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", items);
        result.put("total", total);
        result.put("page", page);
        result.put("page_size", pageSize);
        return result;
    }
}