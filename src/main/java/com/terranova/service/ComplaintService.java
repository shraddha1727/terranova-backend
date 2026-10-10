package com.terranova.service;

import com.terranova.dto.request.AdminRequests.ComplaintUpdateRequest;
import com.terranova.dto.request.ComplaintRequest;
import com.terranova.dto.response.ComplaintResponse;
import com.terranova.exception.NotFoundException;
import com.terranova.model.Complaint;
import com.terranova.model.ComplaintStatus;
import com.terranova.model.NotificationType;
import com.terranova.model.Station;
import com.terranova.model.User;
import com.terranova.repository.ComplaintRepository;
import com.terranova.repository.StationRepository;
import com.terranova.repository.UserRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/** User complaints and admin responses. */
@Service
public class ComplaintService {

    private final ComplaintRepository complaintRepository;
    private final StationRepository stationRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final Clock clock;

    public ComplaintService(ComplaintRepository complaintRepository, StationRepository stationRepository,
                            UserRepository userRepository, NotificationService notificationService, Clock clock) {
        this.complaintRepository = complaintRepository;
        this.stationRepository = stationRepository;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
        this.clock = clock;
    }

    public ComplaintResponse create(String userId, ComplaintRequest req) {
        User user = userRepository.findById(userId).orElseThrow(() -> NotFoundException.of("User", userId));
        Complaint c = new Complaint();
        c.setUserId(user.getId());
        c.setUserName(user.getName());
        if (req.stationId() != null && !req.stationId().isBlank()) {
            Station station = stationRepository.findById(req.stationId())
                    .orElseThrow(() -> NotFoundException.of("Station", req.stationId()));
            c.setStationId(station.getId());
            c.setStationName(station.getName());
        }
        c.setSubject(req.subject().trim());
        c.setDescription(req.description().trim());
        c.setStatus(ComplaintStatus.OPEN);
        LocalDateTime now = LocalDateTime.now(clock);
        c.setCreatedAt(now);
        c.setUpdatedAt(now);
        return ComplaintResponse.from(complaintRepository.save(c));
    }

    public List<ComplaintResponse> mine(String userId) {
        return complaintRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(ComplaintResponse::from).toList();
    }

    public List<ComplaintResponse> all(ComplaintStatus status) {
        List<Complaint> list = status == null
                ? complaintRepository.findAllByOrderByCreatedAtDesc()
                : complaintRepository.findByStatusOrderByCreatedAtDesc(status);
        return list.stream().map(ComplaintResponse::from).toList();
    }

    public ComplaintResponse update(String id, ComplaintUpdateRequest req) {
        Complaint c = complaintRepository.findById(id).orElseThrow(() -> NotFoundException.of("Complaint", id));
        c.setStatus(req.status());
        if (req.adminResponse() != null) {
            c.setAdminResponse(req.adminResponse().isBlank() ? null : req.adminResponse().trim());
        }
        c.setUpdatedAt(LocalDateTime.now(clock));
        Complaint saved = complaintRepository.save(c);
        notificationService.notify(c.getUserId(), NotificationType.COMPLAINT_UPDATE, "Complaint updated",
                "Your complaint \"" + c.getSubject() + "\" is now " + c.getStatus()
                        + (c.getAdminResponse() == null ? "." : ". Response from Terranova: " + c.getAdminResponse()),
                null);
        return ComplaintResponse.from(saved);
    }
}
