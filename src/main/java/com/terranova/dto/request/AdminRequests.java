package com.terranova.dto.request;

import com.terranova.model.BookingStatus;
import com.terranova.model.ComplaintStatus;
import com.terranova.model.ConnectorType;
import com.terranova.model.PointStatus;
import com.terranova.model.StationStatus;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Request bodies for the /api/admin endpoints. */
public final class AdminRequests {

    private AdminRequests() {
    }

    public record StationRequest(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Size(max = 250) String address,
            @NotBlank @Size(max = 60) String city,
            @NotNull @DecimalMin("-90.0") @DecimalMax("90.0") Double latitude,
            @NotNull @DecimalMin("-180.0") @DecimalMax("180.0") Double longitude,
            @NotNull @PositiveOrZero Double pricePerKwh,
            @NotNull @Positive Double pricePerHour,
            StationStatus status,
            List<String> amenities,
            @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d-([01]\\d|2[0-4]):[0-5]\\d$",
                    message = "must look like 06:00-23:00") String openingHours,
            String imageUrl) {
    }

    public record StationStatusRequest(@NotNull StationStatus status) {
    }

    public record PointRequest(
            @NotBlank @Size(max = 10) String pointNumber,
            @NotNull ConnectorType connectorType,
            @NotNull @Positive Double powerKw,
            PointStatus status) {
    }

    public record PointStatusRequest(@NotNull PointStatus status) {
    }

    public record UserStatusRequest(@NotNull Boolean active) {
    }

    public record BookingStatusRequest(@NotNull BookingStatus status) {
    }

    public record ComplaintUpdateRequest(
            @NotNull ComplaintStatus status,
            @Size(max = 2000) String adminResponse) {
    }
}
