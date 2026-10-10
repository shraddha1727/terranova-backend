package com.terranova.controller;

import com.terranova.dto.response.GatewayResponses.CountResponse;
import com.terranova.dto.response.GatewayResponses.NotificationResponse;
import com.terranova.security.AuthUser;
import com.terranova.service.NotificationService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public List<NotificationResponse> list(@AuthenticationPrincipal AuthUser user) {
        return notificationService.list(user.id());
    }

    @GetMapping("/unread-count")
    public CountResponse unreadCount(@AuthenticationPrincipal AuthUser user) {
        return new CountResponse(notificationService.unreadCount(user.id()));
    }

    @PatchMapping("/read-all")
    public ResponseEntity<Void> readAll(@AuthenticationPrincipal AuthUser user) {
        notificationService.markAllRead(user.id());
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/read")
    public NotificationResponse read(@AuthenticationPrincipal AuthUser user, @PathVariable String id) {
        return notificationService.markRead(user.id(), id);
    }
}
