package com.terranova.service;

import com.terranova.dto.response.BookingResponse;
import com.terranova.dto.response.ReportResponses.DashboardResponse;
import com.terranova.dto.response.ReportResponses.PublicStatsResponse;
import com.terranova.dto.response.ReportResponses.RevenueEntry;
import com.terranova.dto.response.ReportResponses.UtilizationEntry;
import com.terranova.exception.BadRequestException;
import com.terranova.model.Booking;
import com.terranova.model.BookingStatus;
import com.terranova.model.ChargingPoint;
import com.terranova.model.ComplaintStatus;
import com.terranova.model.Payment;
import com.terranova.model.PaymentStatus;
import com.terranova.model.PointStatus;
import com.terranova.model.Role;
import com.terranova.model.Station;
import com.terranova.model.StationStatus;
import com.terranova.repository.BookingRepository;
import com.terranova.repository.ChargingPointRepository;
import com.terranova.repository.ComplaintRepository;
import com.terranova.repository.StationRepository;
import com.terranova.repository.UserRepository;
import com.terranova.util.MoneyUtils;
import com.terranova.util.TimeUtils;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationExpression;
import org.springframework.data.mongodb.core.aggregation.BooleanOperators;
import org.springframework.data.mongodb.core.aggregation.ComparisonOperators;
import org.springframework.data.mongodb.core.aggregation.ConditionalOperators;
import org.springframework.data.mongodb.core.aggregation.DateOperators;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Read-side analytics built on MongoDB aggregation pipelines ($match / $project / $group / $cond / $sum).
 */
@Service
public class ReportService {

    static final int UTILIZATION_WINDOW_DAYS = 30;
    private static final int MAX_REPORT_DAYS = 366;

    private final MongoTemplate mongoTemplate;
    private final UserRepository userRepository;
    private final StationRepository stationRepository;
    private final ChargingPointRepository pointRepository;
    private final BookingRepository bookingRepository;
    private final ComplaintRepository complaintRepository;
    private final BookingMapper bookingMapper;
    private final Clock clock;

    public ReportService(MongoTemplate mongoTemplate, UserRepository userRepository,
                         StationRepository stationRepository, ChargingPointRepository pointRepository,
                         BookingRepository bookingRepository, ComplaintRepository complaintRepository,
                         BookingMapper bookingMapper, Clock clock) {
        this.mongoTemplate = mongoTemplate;
        this.userRepository = userRepository;
        this.stationRepository = stationRepository;
        this.pointRepository = pointRepository;
        this.bookingRepository = bookingRepository;
        this.complaintRepository = complaintRepository;
        this.bookingMapper = bookingMapper;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ dashboard

    public DashboardResponse dashboard() {
        LocalDate today = LocalDate.now(clock);
        long todayBookings = mongoTemplate.count(new Query(Criteria.where("startTime")
                .gte(TimeUtils.toDate(today.atStartOfDay()))
                .lt(TimeUtils.toDate(today.plusDays(1).atStartOfDay()))), Booking.class);
        List<BookingResponse> recent = bookingRepository.findTop5ByOrderByCreatedAtDesc().stream()
                .map(bookingMapper::toResponse).toList();
        return new DashboardResponse(
                userRepository.countByRole(Role.USER),
                stationRepository.count(),
                stationRepository.countByStatus(StationStatus.ACTIVE),
                pointRepository.count(),
                pointRepository.countByStatus(PointStatus.AVAILABLE),
                bookingRepository.count(),
                todayBookings,
                totalRevenue(),
                complaintRepository.countByStatusIn(EnumSet.of(ComplaintStatus.OPEN, ComplaintStatus.IN_PROGRESS)),
                bookingRepository.countByStatus(BookingStatus.CHARGING),
                bookingsByStatus(),
                recent);
    }

    /** Sum of all successful (non-refunded) payments. */
    private double totalRevenue() {
        Aggregation agg = Aggregation.newAggregation(
                Aggregation.match(Criteria.where("status").is(PaymentStatus.SUCCESS.name())),
                Aggregation.group().sum("amount").as("total"));
        Document d = mongoTemplate.aggregate(agg, Payment.class, Document.class).getUniqueMappedResult();
        return d == null ? 0.0 : MoneyUtils.round2(((Number) d.get("total")).doubleValue());
    }

    /** Booking count per status, zero-filled for every status. */
    private Map<String, Long> bookingsByStatus() {
        Map<String, Long> result = new LinkedHashMap<>();
        for (BookingStatus s : BookingStatus.values()) {
            result.put(s.name(), 0L);
        }
        Aggregation agg = Aggregation.newAggregation(Aggregation.group("status").count().as("count"));
        for (Document d : mongoTemplate.aggregate(agg, Booking.class, Document.class)) {
            result.put(String.valueOf(d.get("_id")), ((Number) d.get("count")).longValue());
        }
        return result;
    }

    // ------------------------------------------------------------------ revenue per day

    /** Successful revenue per (server-local) day between from and to inclusive, zero-filled. */
    public List<RevenueEntry> revenue(LocalDate from, LocalDate to) {
        LocalDate end = to != null ? to : LocalDate.now(clock);
        LocalDate start = from != null ? from : end.minusDays(29);
        if (start.isAfter(end)) {
            throw new BadRequestException("'from' must not be after 'to'");
        }
        if (ChronoUnit.DAYS.between(start, end) >= MAX_REPORT_DAYS) {
            throw new BadRequestException("Report range must not exceed " + MAX_REPORT_DAYS + " days");
        }

        Aggregation agg = Aggregation.newAggregation(
                Aggregation.match(Criteria.where("status").is(PaymentStatus.SUCCESS.name())
                        .and("paymentDate")
                        .gte(TimeUtils.toDate(start.atStartOfDay()))
                        .lt(TimeUtils.toDate(end.plusDays(1).atStartOfDay()))),
                Aggregation.project("amount")
                        .and(DateOperators.DateToString.dateOf("paymentDate")
                                .toString("%Y-%m-%d")
                                .withTimezone(DateOperators.Timezone.valueOf(TimeUtils.mongoOffset())))
                        .as("day"),
                Aggregation.group("day").sum("amount").as("revenue").count().as("bookings"));

        Map<String, Document> byDay = new HashMap<>();
        for (Document d : mongoTemplate.aggregate(agg, Payment.class, Document.class)) {
            byDay.put(d.getString("_id"), d);
        }
        List<RevenueEntry> result = new ArrayList<>();
        for (LocalDate day = start; !day.isAfter(end); day = day.plusDays(1)) {
            Document d = byDay.get(day.toString());
            double revenue = d == null ? 0.0 : MoneyUtils.round2(((Number) d.get("revenue")).doubleValue());
            long count = d == null ? 0L : ((Number) d.get("bookings")).longValue();
            result.add(new RevenueEntry(day, revenue, count));
        }
        return result;
    }

    // ------------------------------------------------------------------ utilization

    /**
     * Per-station stats over the last 30 days (bookings whose start time falls in the window).
     * utilization = bookedHours / (points * 24 * 30) * 100, where bookedHours counts CONFIRMED, CHECKED_IN,
     * CHARGING and COMPLETED bookings.
     */
    public List<UtilizationEntry> utilization() {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime windowStart = now.minusDays(UTILIZATION_WINDOW_DAYS);

        AggregationExpression isCompleted = statusEq(BookingStatus.COMPLETED);
        AggregationExpression isCancelled = statusEq(BookingStatus.CANCELLED);
        AggregationExpression isConsumed = BooleanOperators.Or.or(statusEq(BookingStatus.CONFIRMED),
                statusEq(BookingStatus.CHECKED_IN), statusEq(BookingStatus.CHARGING), isCompleted);
        AggregationExpression isPaid = ComparisonOperators.valueOf("paymentStatus")
                .equalToValue(PaymentStatus.SUCCESS.name());

        Aggregation agg = Aggregation.newAggregation(
                Aggregation.match(Criteria.where("startTime")
                        .gte(TimeUtils.toDate(windowStart)).lt(TimeUtils.toDate(now))),
                Aggregation.group("stationId")
                        .count().as("totalBookings")
                        .sum(ConditionalOperators.when(isCompleted).then(1).otherwise(0)).as("completedBookings")
                        .sum(ConditionalOperators.when(isCancelled).then(1).otherwise(0)).as("cancelledBookings")
                        .sum(ConditionalOperators.when(isPaid).thenValueOf("amount").otherwise(0)).as("revenue")
                        .sum(ConditionalOperators.when(isConsumed).thenValueOf("durationMinutes").otherwise(0))
                        .as("bookedMinutes"));

        Map<String, Document> byStation = new HashMap<>();
        for (Document d : mongoTemplate.aggregate(agg, Booking.class, Document.class)) {
            byStation.put(d.getString("_id"), d);
        }
        Map<String, Long> pointsPerStation = pointsPerStation();

        List<UtilizationEntry> result = new ArrayList<>();
        for (Station s : stationRepository.findAll()) {
            Document d = byStation.get(s.getId());
            long points = pointsPerStation.getOrDefault(s.getId(), 0L);
            double bookedHours = d == null ? 0 : num(d, "bookedMinutes") / 60.0;
            double capacityHours = points * 24.0 * UTILIZATION_WINDOW_DAYS;
            double utilization = capacityHours == 0 ? 0 : bookedHours / capacityHours * 100.0;
            result.add(new UtilizationEntry(
                    s.getId(), s.getName(),
                    d == null ? 0 : (long) num(d, "totalBookings"),
                    d == null ? 0 : (long) num(d, "completedBookings"),
                    d == null ? 0 : (long) num(d, "cancelledBookings"),
                    d == null ? 0 : MoneyUtils.round2(num(d, "revenue")),
                    MoneyUtils.round2(bookedHours),
                    MoneyUtils.round2(utilization)));
        }
        result.sort(Comparator.comparingDouble(UtilizationEntry::utilizationPercent).reversed()
                .thenComparing(UtilizationEntry::stationName));
        return result;
    }

    private Map<String, Long> pointsPerStation() {
        Aggregation agg = Aggregation.newAggregation(Aggregation.group("stationId").count().as("points"));
        Map<String, Long> map = new HashMap<>();
        for (Document d : mongoTemplate.aggregate(agg, ChargingPoint.class, Document.class)) {
            map.put(d.getString("_id"), (long) num(d, "points"));
        }
        return map;
    }

    private static AggregationExpression statusEq(BookingStatus status) {
        return ComparisonOperators.valueOf("status").equalToValue(status.name());
    }

    private static double num(Document d, String key) {
        Object v = d.get(key);
        return v == null ? 0 : ((Number) v).doubleValue();
    }

    // ------------------------------------------------------------------ public landing stats

    public PublicStatsResponse publicStats() {
        long cities = mongoTemplate.findDistinct(new Query(), "city", Station.class, String.class).size();
        return new PublicStatsResponse(
                stationRepository.count(),
                pointRepository.count(),
                userRepository.countByRole(Role.USER),
                bookingRepository.count(),
                cities);
    }
}
