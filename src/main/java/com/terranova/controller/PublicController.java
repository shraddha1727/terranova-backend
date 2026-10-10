package com.terranova.controller;

import com.terranova.dto.response.ReportResponses.PublicStatsResponse;
import com.terranova.service.ReportService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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
}
