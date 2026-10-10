package com.terranova.controller;

import com.terranova.dto.response.ChargingPointResponse;
import com.terranova.dto.response.FeedbackResponse;
import com.terranova.dto.response.ReportResponses.AvailabilityResponse;
import com.terranova.dto.response.StationResponse;
import com.terranova.model.StationStatus;
import com.terranova.service.BookingService;
import com.terranova.service.ChargingPointService;
import com.terranova.service.FeedbackService;
import com.terranova.service.StationService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/** Public (unauthenticated) station browsing endpoints. */
@RestController
@RequestMapping("/api")
public class StationController {

    private final StationService stationService;
    private final ChargingPointService pointService;
    private final FeedbackService feedbackService;
    private final BookingService bookingService;

    public StationController(StationService stationService, ChargingPointService pointService,
                             FeedbackService feedbackService, BookingService bookingService) {
        this.stationService = stationService;
        this.pointService = pointService;
        this.feedbackService = feedbackService;
        this.bookingService = bookingService;
    }

    @GetMapping("/stations")
    public List<StationResponse> list(@RequestParam(required = false) StationStatus status,
                                      @RequestParam(required = false) String city,
                                      @RequestParam(required = false) String q,
                                      @RequestParam(required = false) Double lat,
                                      @RequestParam(required = false) Double lng) {
        return stationService.search(status, city, q, lat, lng);
    }

    @GetMapping("/stations/{id}")
    public StationResponse get(@PathVariable String id) {
        return stationService.get(id);
    }

    @GetMapping("/stations/{id}/points")
    public List<ChargingPointResponse> points(@PathVariable String id) {
        return pointService.listByStation(id);
    }

    @GetMapping("/stations/{id}/feedback")
    public List<FeedbackResponse> feedback(@PathVariable String id) {
        return feedbackService.forStation(id);
    }

    @GetMapping("/points/{pointId}/availability")
    public AvailabilityResponse availability(@PathVariable String pointId,
                                             @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return bookingService.availability(pointId, date);
    }
}
