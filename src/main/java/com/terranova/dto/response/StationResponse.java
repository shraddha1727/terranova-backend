package com.terranova.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.terranova.model.Station;
import com.terranova.model.StationStatus;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Station as returned by the API, including computed fields.
 * {@code distanceKm} is only serialised when the client supplied lat/lng.
 */
public record StationResponse(
        String id,
        String name,
        String address,
        String city,
        double latitude,
        double longitude,
        double pricePerKwh,
        double pricePerHour,
        StationStatus status,
        List<String> amenities,
        String openingHours,
        String imageUrl,
        int totalPoints,
        int availablePoints,
        double averageRating,
        int ratingCount,
        LocalDateTime createdAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) Double distanceKm) {

    public static StationResponse from(Station s, int totalPoints, int availablePoints,
                                       double averageRating, int ratingCount, Double distanceKm) {
        return new StationResponse(s.getId(), s.getName(), s.getAddress(), s.getCity(),
                s.getLatitude(), s.getLongitude(), s.getPricePerKwh(), s.getPricePerHour(), s.getStatus(),
                s.getAmenities(), s.getOpeningHours(), s.getImageUrl(),
                totalPoints, availablePoints, averageRating, ratingCount, s.getCreatedAt(), distanceKm);
    }
}
