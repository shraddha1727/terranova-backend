package com.terranova.dto.response;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Small read-model records for dashboards, reports, stats and availability. */
public final class ReportResponses {

    private ReportResponses() {
    }

    public record DashboardResponse(
            long totalUsers,
            long totalStations,
            long activeStations,
            long totalPoints,
            long availablePoints,
            long totalBookings,
            long todayBookings,
            double totalRevenue,
            long openComplaints,
            long activeSessions,
            Map<String, Long> bookingsByStatus,
            List<BookingResponse> recentBookings) {
    }

    public record RevenueEntry(LocalDate date, double revenue, long bookings) {
    }

    public record UtilizationEntry(
            String stationId,
            String stationName,
            long totalBookings,
            long completedBookings,
            long cancelledBookings,
            double revenue,
            double bookedHours,
            double utilizationPercent) {
    }

    public record PublicStatsResponse(long stations, long chargingPoints, long users, long bookings, long cities) {
    }

    public record TimeSlot(LocalDateTime startTime, LocalDateTime endTime) {
    }

    public record AvailabilityResponse(String pointId, LocalDate date, List<TimeSlot> booked) {
    }
}
