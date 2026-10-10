package com.terranova.controller;

import com.terranova.dto.request.BookingActionRequests.CheckInRequest;
import com.terranova.dto.request.BookingActionRequests.SessionStartRequest;
import com.terranova.dto.request.BookingRequest;
import com.terranova.dto.response.BookingResponse;
import com.terranova.dto.response.ChargingSessionResponse;
import com.terranova.security.AuthUser;
import com.terranova.service.BookingService;
import com.terranova.service.ChargingSessionService;
import com.terranova.service.InvoiceService;
import com.terranova.service.InvoiceService.Invoice;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/bookings")
public class BookingController {

    private final BookingService bookingService;
    private final ChargingSessionService sessionService;
    private final InvoiceService invoiceService;

    public BookingController(BookingService bookingService, ChargingSessionService sessionService,
                             InvoiceService invoiceService) {
        this.bookingService = bookingService;
        this.sessionService = sessionService;
        this.invoiceService = invoiceService;
    }

    @PostMapping
    public ResponseEntity<BookingResponse> create(@AuthenticationPrincipal AuthUser user,
                                                  @Valid @RequestBody BookingRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(bookingService.create(user.id(), req));
    }

    @GetMapping("/my")
    public List<BookingResponse> my(@AuthenticationPrincipal AuthUser user,
                                    @RequestParam(defaultValue = "all") String type) {
        return bookingService.myBookings(user.id(), type);
    }

    @GetMapping("/{id}")
    public BookingResponse get(@AuthenticationPrincipal AuthUser user, @PathVariable String id) {
        return bookingService.get(user, id);
    }

    @PutMapping("/{id}/cancel")
    public BookingResponse cancel(@AuthenticationPrincipal AuthUser user, @PathVariable String id) {
        return bookingService.cancel(user, id);
    }

    @GetMapping("/{id}/invoice")
    public ResponseEntity<byte[]> invoice(@AuthenticationPrincipal AuthUser user, @PathVariable String id) {
        Invoice invoice = invoiceService.generate(user, id);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(invoice.fileName()).build().toString())
                .body(invoice.pdf());
    }

    @PostMapping("/{id}/checkin")
    public BookingResponse checkIn(@AuthenticationPrincipal AuthUser user, @PathVariable String id,
                                   @Valid @RequestBody CheckInRequest req) {
        return bookingService.userCheckIn(user, id, req.code());
    }

    @PostMapping("/{id}/session/start")
    public BookingResponse startSession(@AuthenticationPrincipal AuthUser user, @PathVariable String id,
                                        @Valid @RequestBody(required = false) SessionStartRequest req) {
        return sessionService.start(user, id, req);
    }

    @GetMapping("/{id}/session")
    public ChargingSessionResponse session(@AuthenticationPrincipal AuthUser user, @PathVariable String id) {
        return sessionService.get(user, id);
    }

    @PostMapping("/{id}/session/stop")
    public BookingResponse stopSession(@AuthenticationPrincipal AuthUser user, @PathVariable String id) {
        return sessionService.stop(user, id);
    }
}
