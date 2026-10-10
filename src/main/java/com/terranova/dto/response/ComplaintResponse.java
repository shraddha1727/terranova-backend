package com.terranova.dto.response;

import com.terranova.model.Complaint;
import com.terranova.model.ComplaintStatus;

import java.time.LocalDateTime;

public record ComplaintResponse(
        String id,
        String userId,
        String userName,
        String stationId,
        String stationName,
        String subject,
        String description,
        ComplaintStatus status,
        String adminResponse,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {

    public static ComplaintResponse from(Complaint c) {
        return new ComplaintResponse(c.getId(), c.getUserId(), c.getUserName(), c.getStationId(),
                c.getStationName(), c.getSubject(), c.getDescription(), c.getStatus(), c.getAdminResponse(),
                c.getCreatedAt(), c.getUpdatedAt());
    }
}
