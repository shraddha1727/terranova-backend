package com.terranova.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ComplaintRequest(
        String stationId,
        @NotBlank @Size(max = 150) String subject,
        @NotBlank @Size(max = 2000) String description) {
}
