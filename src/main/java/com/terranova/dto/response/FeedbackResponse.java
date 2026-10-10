package com.terranova.dto.response;

import com.terranova.model.Feedback;

import java.time.LocalDateTime;

public record FeedbackResponse(
        String id,
        String userId,
        String userName,
        String stationId,
        String stationName,
        int rating,
        String comments,
        LocalDateTime createdAt) {

    public static FeedbackResponse from(Feedback f) {
        return new FeedbackResponse(f.getId(), f.getUserId(), f.getUserName(), f.getStationId(),
                f.getStationName(), f.getRating(), f.getComments(), f.getCreatedAt());
    }
}
