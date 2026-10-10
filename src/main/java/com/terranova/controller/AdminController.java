package com.terranova.controller;

import com.terranova.dto.request.AdminRequests.BookingStatusRequest;
import com.terranova.dto.request.BookingActionRequests.CheckInRequest;
import com.terranova.dto.request.AdminRequests.ComplaintUpdateRequest;
import com.terranova.dto.request.AdminRequests.PointRequest;
import com.terranova.dto.request.AdminRequests.PointStatusRequest;
import com.terranova.dto.request.AdminRequests.StationRequest;
import com.terranova.dto.request.AdminRequests.StationStatusRequest;
import com.terranova.dto.request.AdminRequests.UserStatusRequest;
import com.terranova.dto.response.BookingResponse;
import com.terranova.dto.response.ChargingPointResponse;
import com.terranova.dto.response.ComplaintResponse;
import com.terranova.dto.response.FeedbackResponse;
import com.terranova.dto.response.PageResponse;
import com.terranova.dto.response.PaymentResponse;
import com.terranova.dto.response.ReportResponses.DashboardResponse;
import com.terranova.dto.response.ReportResponses.RevenueEntry;
import com.terranova.dto.response.ReportResponses.UtilizationEntry;
import com.terranova.dto.response.StationResponse;
import com.terranova.dto.response.UserResponse;
import com.terranova.model.BookingStatus;
import com.terranova.model.ComplaintStatus;
import com.terranova.model.PaymentStatus;
import com.terranova.model.Role;
import com.terranova.security.AuthUser;
import com.terranova.service.BookingService;
import com.terranova.service.ChargingPointService;
import com.terranova.service.ChargingSessionService;
import com.terranova.service.ComplaintService;
import com.terranova.service.FeedbackService;
import com.terranova.service.PaymentService;
import com.terranova.service.ReportService;
import com.terranova.service.StationService;
import com.terranova.service.UserAdminService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/** All /api/admin endpoints. Access restricted to ROLE_ADMIN in SecurityConfig. */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private static final int MAX_PAGE_SIZE = 100;

    private final ReportService reportService;
    private final StationService stationService;
    private final ChargingPointService pointService;
    private final UserAdminService userAdminService;
    private final BookingService bookingService;
    private final PaymentService paymentService;
    private final ComplaintService complaintService;
    private final FeedbackService feedbackService;
    private final ChargingSessionService sessionService;

    public AdminController(ReportService reportService, StationService stationService,
                           ChargingPointService pointService, UserAdminService userAdminService,
                           BookingService bookingService, PaymentService paymentService,
                           ComplaintService complaintService, FeedbackService feedbackService,
                           ChargingSessionService sessionService) {
        this.reportService = reportService;
        this.stationService = stationService;
        this.pointService = pointService;
        this.userAdminService = userAdminService;
        this.bookingService = bookingService;
        this.paymentService = paymentService;
        this.complaintService = complaintService;
        this.feedbackService = feedbackService;
        this.sessionService = sessionService;
    }

    // ---------------------------------------------------------------- dashboard & reports

    @GetMapping("/dashboard")
    public DashboardResponse dashboard() {
        return reportService.dashboard();
    }

    @GetMapping("/reports/revenue")
    public List<RevenueEntry> revenue(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportService.revenue(from, to);
    }

    @GetMapping("/reports/utilization")
    public List<UtilizationEntry> utilization() {
        return reportService.utilization();
    }

    // ---------------------------------------------------------------- stations & points

    @GetMapping("/stations")
    public List<StationResponse> stations() {
        return stationService.findAll();
    }

    @PostMapping("/stations")
    public ResponseEntity<StationResponse> createStation(@Valid @RequestBody StationRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(stationService.create(req));
    }

    @PutMapping("/stations/{id}")
    public StationResponse updateStation(@PathVariable String id, @Valid @RequestBody StationRequest req) {
        return stationService.update(id, req);
    }

    @PatchMapping("/stations/{id}/status")
    public StationResponse stationStatus(@PathVariable String id, @Valid @RequestBody StationStatusRequest req) {
        return stationService.updateStatus(id, req.status());
    }

    @DeleteMapping("/stations/{id}")
    public ResponseEntity<Void> deleteStation(@PathVariable String id) {
        stationService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/stations/{id}/points")
    public ResponseEntity<ChargingPointResponse> createPoint(@PathVariable String id,
                                                             @Valid @RequestBody PointRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(pointService.create(id, req));
    }

    @PutMapping("/points/{pointId}")
    public ChargingPointResponse updatePoint(@PathVariable String pointId, @Valid @RequestBody PointRequest req) {
        return pointService.update(pointId, req);
    }

    @PatchMapping("/points/{pointId}/status")
    public ChargingPointResponse pointStatus(@PathVariable String pointId, @Valid @RequestBody PointStatusRequest req) {
        return pointService.updateStatus(pointId, req.status());
    }

    @DeleteMapping("/points/{pointId}")
    public ResponseEntity<Void> deletePoint(@PathVariable String pointId) {
        pointService.delete(pointId);
        return ResponseEntity.noContent().build();
    }

    // ---------------------------------------------------------------- users

    @GetMapping("/users")
    public PageResponse<UserResponse> users(@RequestParam(required = false) String q,
                                            @RequestParam(required = false) Role role,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        return userAdminService.search(q, role, page(page), size(size));
    }

    @PatchMapping("/users/{id}/status")
    public UserResponse userStatus(@AuthenticationPrincipal AuthUser admin, @PathVariable String id,
                                   @Valid @RequestBody UserStatusRequest req) {
        return userAdminService.setActive(admin.id(), id, req.active());
    }

    // ---------------------------------------------------------------- bookings & payments

    @GetMapping("/bookings")
    public PageResponse<BookingResponse> bookings(
            @RequestParam(required = false) BookingStatus status,
            @RequestParam(required = false) String stationId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return bookingService.adminSearch(status, stationId, from, to, page(page), size(size));
    }

    @PatchMapping("/bookings/{id}/status")
    public BookingResponse bookingStatus(@PathVariable String id, @Valid @RequestBody BookingStatusRequest req) {
        return bookingService.adminUpdateStatus(id, req.status());
    }

    /** QR check-in at the charger: the admin scans the code shown on the user's ticket. */
    @PostMapping("/bookings/checkin")
    public BookingResponse checkIn(@Valid @RequestBody CheckInRequest req) {
        return bookingService.adminCheckIn(req.code());
    }

    @GetMapping("/sessions/active")
    public List<BookingResponse> activeSessions() {
        return sessionService.activeSessions();
    }

    @GetMapping("/payments")
    public PageResponse<PaymentResponse> payments(@RequestParam(required = false) PaymentStatus status,
                                                  @RequestParam(defaultValue = "0") int page,
                                                  @RequestParam(defaultValue = "20") int size) {
        return paymentService.adminSearch(status, page(page), size(size));
    }

    // ---------------------------------------------------------------- complaints & feedback

    @GetMapping("/complaints")
    public List<ComplaintResponse> complaints(@RequestParam(required = false) ComplaintStatus status) {
        return complaintService.all(status);
    }

    @PatchMapping("/complaints/{id}")
    public ComplaintResponse updateComplaint(@PathVariable String id, @Valid @RequestBody ComplaintUpdateRequest req) {
        return complaintService.update(id, req);
    }

    @GetMapping("/feedback")
    public List<FeedbackResponse> feedback() {
        return feedbackService.all();
    }

    private static int page(int page) {
        return Math.max(page, 0);
    }

    private static int size(int size) {
        return Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
    }
}
