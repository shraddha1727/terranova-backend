package com.terranova.controller;

import com.terranova.dto.request.ComplaintRequest;
import com.terranova.dto.request.FeedbackRequest;
import com.terranova.dto.response.ComplaintResponse;
import com.terranova.dto.response.FeedbackResponse;
import com.terranova.security.AuthUser;
import com.terranova.service.ComplaintService;
import com.terranova.service.FeedbackService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Feedback and complaints raised by users. */
@RestController
@RequestMapping("/api")
public class SupportController {

    private final FeedbackService feedbackService;
    private final ComplaintService complaintService;

    public SupportController(FeedbackService feedbackService, ComplaintService complaintService) {
        this.feedbackService = feedbackService;
        this.complaintService = complaintService;
    }

    @PostMapping("/feedback")
    public ResponseEntity<FeedbackResponse> feedback(@AuthenticationPrincipal AuthUser user,
                                                     @Valid @RequestBody FeedbackRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(feedbackService.create(user.id(), req));
    }

    @PostMapping("/complaints")
    public ResponseEntity<ComplaintResponse> complaint(@AuthenticationPrincipal AuthUser user,
                                                       @Valid @RequestBody ComplaintRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(complaintService.create(user.id(), req));
    }

    @GetMapping("/complaints/my")
    public List<ComplaintResponse> myComplaints(@AuthenticationPrincipal AuthUser user) {
        return complaintService.mine(user.id());
    }
}
