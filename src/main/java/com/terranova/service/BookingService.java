package com.terranova.service;

import com.terranova.dto.request.BookingRequest;
import com.terranova.dto.response.BookingResponse;
import com.terranova.dto.response.PageResponse;
import com.terranova.dto.response.ReportResponses.AvailabilityResponse;
import com.terranova.dto.response.ReportResponses.TimeSlot;
import com.terranova.exception.BadRequestException;
import com.terranova.exception.ConflictException;
import com.terranova.exception.ForbiddenException;
import com.terranova.exception.NotFoundException;
import com.terranova.model.Booking;
import com.terranova.model.BookingStatus;
import com.terranova.model.ChargingPoint;
import com.terranova.model.NotificationType;
import com.terranova.model.PaymentStatus;
import com.terranova.model.Station;
import com.terranova.model.User;
import com.terranova.repository.BookingRepository;
import com.terranova.repository.ChargingPointRepository;
import com.terranova.repository.StationRepository;
import com.terranova.repository.UserRepository;
import com.terranova.security.AuthUser;
import com.terranova.util.MoneyUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;

/**
 * Booking lifecycle: create (slot-conflict detection, amount, check-in code), cancel (with refund routing),
 * QR check-in, admin search / status changes, availability, and the scheduled housekeeping.
 * Charging sessions themselves live in {@link ChargingSessionService}.
 */
@Service
public class BookingService {

    public static final int MIN_DURATION = 30;
    public static final int MAX_DURATION = 240;
    public static final int DURATION_STEP = 15;
    public static final int PENDING_EXPIRY_MINUTES = 15;
    public static final int CANCEL_CUTOFF_MINUTES = 30;
    public static final int CHECK_IN_EARLY_MINUTES = 15;
    public static final int REMINDER_MINUTES = 30;

    private static final Logger log = LoggerFactory.getLogger(BookingService.class);
    private static final DateTimeFormatter SLOT_FMT = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", Locale.ENGLISH);

    private final BookingRepository bookingRepository;
    private final ChargingPointRepository pointRepository;
    private final StationRepository stationRepository;
    private final UserRepository userRepository;
    private final RefundService refundService;
    private final NotificationService notificationService;
    private final ChargingSessionService sessionService;
    private final CheckInCodeGenerator codeGenerator;
    private final BookingMapper mapper;
    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    public BookingService(BookingRepository bookingRepository, ChargingPointRepository pointRepository,
                          StationRepository stationRepository, UserRepository userRepository,
                          RefundService refundService, NotificationService notificationService,
                          ChargingSessionService sessionService, CheckInCodeGenerator codeGenerator,
                          BookingMapper mapper, MongoTemplate mongoTemplate, Clock clock) {
        this.bookingRepository = bookingRepository;
        this.pointRepository = pointRepository;
        this.stationRepository = stationRepository;
        this.userRepository = userRepository;
        this.refundService = refundService;
        this.notificationService = notificationService;
        this.sessionService = sessionService;
        this.codeGenerator = codeGenerator;
        this.mapper = mapper;
        this.mongoTemplate = mongoTemplate;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ create

    public BookingResponse create(String userId, BookingRequest req) {
        LocalDateTime now = LocalDateTime.now(clock);
        int duration = req.durationMinutes();
        validateDuration(duration);
        LocalDateTime start = req.startTime().withSecond(0).withNano(0);
        if (!start.isAfter(now)) {
            throw new BadRequestException("Start time must be in the future");
        }
        LocalDateTime end = start.plusMinutes(duration);

        ChargingPoint point = pointRepository.findById(req.pointId())
                .orElseThrow(() -> NotFoundException.of("Charging point", req.pointId()));
        if (point.isOutOfService()) {
            throw new BadRequestException("Charging point " + point.getPointNumber() + " is out of service");
        }
        Station station = stationRepository.findById(point.getStationId())
                .orElseThrow(() -> NotFoundException.of("Station", point.getStationId()));
        if (!station.isBookable()) {
            throw new BadRequestException("Station is not accepting bookings (status " + station.getStatus() + ")");
        }
        User user = userRepository.findById(userId).orElseThrow(() -> NotFoundException.of("User", userId));

        ensureSlotFree(point.getId(), start, end, now);

        Booking b = new Booking();
        b.setUserId(user.getId());
        b.setUserName(user.getName());
        b.setUserEmail(user.getEmail());
        b.setStationId(station.getId());
        b.setStationName(station.getName());
        b.setPointId(point.getId());
        b.setPointNumber(point.getPointNumber());
        b.setConnectorType(point.getConnectorType());
        b.setStartTime(start);
        b.setEndTime(end);
        b.setDurationMinutes(duration);
        b.setAmount(calculateAmount(station.getPricePerHour(), duration));
        b.setStatus(BookingStatus.PENDING_PAYMENT);
        b.setPaymentStatus(PaymentStatus.PENDING);
        b.setCheckInCode(codeGenerator.next());
        b.setCreatedAt(now);
        Booking saved = bookingRepository.save(b);
        notificationService.notify(user.getId(), NotificationType.BOOKING_CREATED, "Booking created",
                "Your slot at " + station.getName() + " (" + point.getPointNumber() + ") on "
                        + start.format(SLOT_FMT) + " is reserved. Complete the payment of Rs. "
                        + String.format(Locale.ROOT, "%.2f", saved.getAmount()) + " within "
                        + PENDING_EXPIRY_MINUTES + " minutes to confirm it.", saved.getId());
        return mapper.toResponse(saved);
    }

    /** Amount = pricePerHour * durationMinutes / 60, rounded half-up to 2 decimals. */
    public static double calculateAmount(double pricePerHour, int durationMinutes) {
        return MoneyUtils.round2(pricePerHour * durationMinutes / 60.0);
    }

    static void validateDuration(int duration) {
        if (duration < MIN_DURATION || duration > MAX_DURATION || duration % DURATION_STEP != 0) {
            throw new BadRequestException("Duration must be between " + MIN_DURATION + " and " + MAX_DURATION
                    + " minutes in steps of " + DURATION_STEP);
        }
    }

    /** 409 if another booking on the same point still holds an overlapping slot. Expired pending ones are ignored. */
    private void ensureSlotFree(String pointId, LocalDateTime start, LocalDateTime end, LocalDateTime now) {
        boolean clash = bookingRepository
                .findByPointIdAndStatusInAndStartTimeLessThanAndEndTimeGreaterThan(
                        pointId, Booking.ACTIVE_STATUSES, end, start)
                .stream()
                .anyMatch(existing -> existing.holdsSlot(now, PENDING_EXPIRY_MINUTES) && existing.overlaps(start, end));
        if (clash) {
            throw new ConflictException("Slot already booked");
        }
    }

    // ------------------------------------------------------------------ read

    public List<BookingResponse> myBookings(String userId, String type) {
        String t = type == null ? "all" : type.trim().toLowerCase(Locale.ROOT);
        LocalDateTime now = LocalDateTime.now(clock);
        List<Booking> all = bookingRepository.findByUserIdOrderByStartTimeDesc(userId);
        List<Booking> filtered = switch (t) {
            case "upcoming" -> all.stream()
                    .filter(b -> isUpcoming(b, now))
                    .sorted(Comparator.comparing(Booking::getStartTime))
                    .toList();
            case "past" -> all.stream().filter(b -> !isUpcoming(b, now)).toList();
            case "all" -> all;
            default -> throw new BadRequestException("type must be one of upcoming, past, all");
        };
        return filtered.stream().map(mapper::toResponse).toList();
    }

    private static boolean isUpcoming(Booking b, LocalDateTime now) {
        return b.holdsSlot(now, PENDING_EXPIRY_MINUTES) && b.getEndTime().isAfter(now);
    }

    public BookingResponse get(AuthUser user, String bookingId) {
        return mapper.toResponse(getOwned(user, bookingId));
    }

    /** Loads a booking the caller may see: its owner or any admin (403 otherwise). */
    public Booking getOwned(AuthUser user, String bookingId) {
        Booking b = bookingRepository.findById(bookingId)
                .orElseThrow(() -> NotFoundException.of("Booking", bookingId));
        checkAccess(user, b);
        return b;
    }

    public static void checkAccess(AuthUser user, Booking b) {
        if (!user.isAdmin() && !b.getUserId().equals(user.id())) {
            throw new ForbiddenException("You do not have access to this booking");
        }
    }

    public AvailabilityResponse availability(String pointId, LocalDate date) {
        if (!pointRepository.existsById(pointId)) {
            throw NotFoundException.of("Charging point", pointId);
        }
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime dayEnd = dayStart.plusDays(1);
        List<TimeSlot> booked = bookingRepository
                .findByPointIdAndStatusInAndStartTimeLessThanAndEndTimeGreaterThan(
                        pointId, Booking.ACTIVE_STATUSES, dayEnd, dayStart)
                .stream()
                .filter(b -> b.holdsSlot(now, PENDING_EXPIRY_MINUTES))
                .sorted(Comparator.comparing(Booking::getStartTime))
                .map(b -> new TimeSlot(b.getStartTime(), b.getEndTime()))
                .toList();
        return new AvailabilityResponse(pointId, date, booked);
    }

    // ------------------------------------------------------------------ cancel

    /**
     * Cancels a PENDING_PAYMENT or CONFIRMED booking that starts more than 30 minutes from now.
     * If it was paid, the refund is routed by {@link RefundService} (wallet / Razorpay / mock).
     */
    public BookingResponse cancel(AuthUser user, String bookingId) {
        Booking b = getOwned(user, bookingId);
        if (!Booking.CANCELLABLE_STATUSES.contains(b.getStatus())) {
            throw new BadRequestException("Only pending or confirmed bookings can be cancelled (current status "
                    + b.getStatus() + ")");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (!b.getStartTime().isAfter(now.plusMinutes(CANCEL_CUTOFF_MINUTES))) {
            throw new BadRequestException("Bookings can only be cancelled more than " + CANCEL_CUTOFF_MINUTES
                    + " minutes before the start time");
        }
        cancelAndRefund(b, "Your booking at " + b.getStationName() + " on " + b.getStartTime().format(SLOT_FMT)
                + " has been cancelled.");
        return mapper.toResponse(bookingRepository.save(b));
    }

    private void cancelAndRefund(Booking b, String message) {
        b.setStatus(BookingStatus.CANCELLED);
        notificationService.notify(b.getUserId(), NotificationType.BOOKING_CANCELLED, "Booking cancelled",
                message, b.getId());
        refundService.refund(b);
    }

    // ------------------------------------------------------------------ QR check-in

    /** Admin scans the QR code at the charger. */
    public BookingResponse adminCheckIn(String code) {
        Booking b = bookingRepository.findByCheckInCode(normalizeCode(code))
                .orElseThrow(() -> new NotFoundException("No booking found for check-in code " + code));
        return mapper.toResponse(checkIn(b));
    }

    /** User "scans the charger" by entering/scanning their own code. */
    public BookingResponse userCheckIn(AuthUser user, String bookingId, String code) {
        Booking b = getOwned(user, bookingId);
        if (b.getCheckInCode() == null || !b.getCheckInCode().equals(normalizeCode(code))) {
            throw new BadRequestException("Invalid check-in code for this booking");
        }
        return mapper.toResponse(checkIn(b));
    }

    Booking checkIn(Booking b) {
        if (b.getStatus() != BookingStatus.CONFIRMED) {
            throw new BadRequestException("Only CONFIRMED bookings can be checked in (current status "
                    + b.getStatus() + ")");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (!b.isWithinCheckInWindow(now, CHECK_IN_EARLY_MINUTES)) {
            String when = now.isBefore(b.getStartTime()) ? "opens at "
                    + b.getStartTime().minusMinutes(CHECK_IN_EARLY_MINUTES).format(SLOT_FMT) : "has closed";
            throw new BadRequestException("Check-in is only possible from " + CHECK_IN_EARLY_MINUTES
                    + " minutes before the start until the end of the slot; check-in " + when);
        }
        b.setStatus(BookingStatus.CHECKED_IN);
        b.setCheckedInAt(now);
        Booking saved = bookingRepository.save(b);
        notificationService.notify(b.getUserId(), NotificationType.CHECKED_IN, "Checked in",
                "You are checked in at " + b.getStationName() + " (" + b.getPointNumber()
                        + "). Plug in and start charging.", b.getId());
        return saved;
    }

    private static String normalizeCode(String code) {
        return code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
    }

    // ------------------------------------------------------------------ admin

    public PageResponse<BookingResponse> adminSearch(BookingStatus status, String stationId,
                                                     LocalDate from, LocalDate to, int page, int size) {
        List<Criteria> criteria = new ArrayList<>();
        if (status != null) {
            criteria.add(Criteria.where("status").is(status));
        }
        if (stationId != null && !stationId.isBlank()) {
            criteria.add(Criteria.where("stationId").is(stationId));
        }
        if (from != null) {
            criteria.add(Criteria.where("startTime").gte(from.atStartOfDay()));
        }
        if (to != null) {
            criteria.add(Criteria.where("startTime").lt(to.plusDays(1).atStartOfDay()));
        }
        Criteria where = criteria.isEmpty() ? new Criteria() : new Criteria().andOperator(criteria);
        long total = mongoTemplate.count(new Query(where), Booking.class);
        Query query = new Query(where)
                .with(PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "startTime")));
        List<Booking> items = mongoTemplate.find(query, Booking.class);
        return PageResponse.of(items, mapper::toResponse, page, size, total);
    }

    /** Admin override. Cancelling a paid booking refunds it; leaving CHARGING stops the session. */
    public BookingResponse adminUpdateStatus(String bookingId, BookingStatus status) {
        Booking b = bookingRepository.findById(bookingId)
                .orElseThrow(() -> NotFoundException.of("Booking", bookingId));
        if (b.getStatus() == BookingStatus.CHARGING && status != BookingStatus.CHARGING) {
            sessionService.finish(b, LocalDateTime.now(clock), false);
        }
        if (status == BookingStatus.CANCELLED && b.getStatus() != BookingStatus.CANCELLED) {
            cancelAndRefund(b, "Your booking at " + b.getStationName() + " on " + b.getStartTime().format(SLOT_FMT)
                    + " was cancelled by Terranova support.");
        } else {
            b.setStatus(status);
            if (status == BookingStatus.CHECKED_IN && b.getCheckedInAt() == null) {
                b.setCheckedInAt(LocalDateTime.now(clock));
            }
        }
        return mapper.toResponse(bookingRepository.save(b));
    }

    // ------------------------------------------------------------------ housekeeping (scheduled)

    /** PENDING_PAYMENT bookings older than 15 minutes are auto-cancelled. */
    public int expireStalePendingBookings() {
        LocalDateTime cutoff = LocalDateTime.now(clock).minusMinutes(PENDING_EXPIRY_MINUTES);
        List<Booking> stale = bookingRepository.findByStatusAndCreatedAtBefore(BookingStatus.PENDING_PAYMENT, cutoff);
        for (Booking b : stale) {
            b.setStatus(BookingStatus.CANCELLED);
            bookingRepository.save(b);
            notificationService.notify(b.getUserId(), NotificationType.BOOKING_CANCELLED, "Booking expired",
                    "Your booking at " + b.getStationName() + " on " + b.getStartTime().format(SLOT_FMT)
                            + " was cancelled because payment was not completed within "
                            + PENDING_EXPIRY_MINUTES + " minutes.", b.getId());
        }
        if (!stale.isEmpty()) {
            log.info("Expired {} unpaid booking(s)", stale.size());
        }
        return stale.size();
    }

    /** CONFIRMED / CHECKED_IN bookings whose end time has passed become COMPLETED (no session). */
    public int completeFinishedBookings() {
        List<Booking> done = bookingRepository.findByStatusInAndEndTimeLessThanEqual(
                EnumSet.of(BookingStatus.CONFIRMED, BookingStatus.CHECKED_IN), LocalDateTime.now(clock));
        for (Booking b : done) {
            b.setStatus(BookingStatus.COMPLETED);
            bookingRepository.save(b);
        }
        if (!done.isEmpty()) {
            log.info("Marked {} booking(s) as COMPLETED", done.size());
        }
        return done.size();
    }

    /** One REMINDER per CONFIRMED booking, 30 minutes before it starts. */
    public int sendReminders() {
        LocalDateTime now = LocalDateTime.now(clock);
        List<Booking> due = bookingRepository
                .findByStatusAndReminderSentFalseAndStartTimeBetween(
                        BookingStatus.CONFIRMED, now, now.plusMinutes(REMINDER_MINUTES).plusSeconds(1));
        for (Booking b : due) {
            b.setReminderSent(true);
            bookingRepository.save(b);
            long minutes = Math.max(1, java.time.Duration.between(now, b.getStartTime()).toMinutes());
            notificationService.notify(b.getUserId(), NotificationType.REMINDER, "Charging slot starts soon",
                    "Your slot at " + b.getStationName() + " (" + b.getPointNumber() + ") starts in " + minutes
                            + " minutes, at " + b.getStartTime().format(SLOT_FMT) + ". Show check-in code "
                            + b.getCheckInCode() + " at the charger.", b.getId());
        }
        return due.size();
    }
}
