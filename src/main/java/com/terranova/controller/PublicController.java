package com.terranova.controller;

import com.terranova.dto.response.ReportResponses.PublicStatsResponse;
import com.terranova.service.ReportService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api/public")
public class PublicController {

    private final ReportService reportService;

    public PublicController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/stats")
    public PublicStatsResponse stats() {
        return reportService.publicStats();
    }

    /**
     * Liveness ping for the keep-alive poller (KeepAliveScheduler and
     * .github/workflows/keep-alive.yml). Touches nothing — no database, no auth — so it
     * stays cheap and answers even when MongoDB is slow.
     */
    @GetMapping("/ping")
    public Map<String, String> ping() {
        return Map.of("status", "ok", "time", Instant.now().toString());
    }
}
