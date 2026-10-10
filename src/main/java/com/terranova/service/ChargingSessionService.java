package com.terranova.service;

import com.terranova.dto.request.BookingActionRequests.SessionStartRequest;
import com.terranova.dto.response.BookingResponse;
import com.terranova.dto.response.ChargingSessionResponse;
import com.terranova.exception.BadRequestException;
import com.terranova.exception.NotFoundException;
import com.terranova.model.Booking;
import com.terranova.model.BookingStatus;
import com.terranova.model.ChargingPoint;
import com.terranova.model.ChargingSession;
import com.terranova.model.NotificationType;
import com.terranova.model.PointStatus;
import com.terranova.repository.BookingRepository;
import com.terranova.repository.ChargingPointRepository;
import com.terranova.security.AuthUser;
import com.terranova.util.MoneyUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Simulated charging sessions: start after check-in, live progress on every read, stop manually,
 * automatically when the target SoC is reached, or when the booked slot ends (scheduler).
 * The charging point is OCCUPIED while a session runs.
 */
@Service
public class ChargingSessionService {

    public static final double DEFAULT_CAPACITY_KWH = 40.0;

    private static final Logger log = LoggerFactory.getLogger(ChargingSessionService.class);

    private final BookingRepository bookingRepository;
    private final ChargingPointRepository pointRepository;
    private final ChargingSessionCalculator calculator;
    private final NotificationService notificationService;
    private final BookingMapper mapper;
    private final Clock clock;

    public ChargingSessionService(BookingRepository bookingRepository, ChargingPointRepository pointRepository,
                                  ChargingSessionCalculator calculator, NotificationService notificationService,
                                  BookingMapper mapper, Clock clock) {
        this.bookingRepository = bookingRepository;
        this.pointRepository = pointRepository;
        this.calculator = calculator;
        this.notificationService = notificationService;
        this.mapper = mapper;
        this.clock = clock;
    }

    public BookingResponse start(AuthUser user, String bookingId, SessionStartRequest req) {
        Booking b = load(user, bookingId);
        if (b.getStatus() != BookingStatus.CHECKED_IN) {
            throw new BadRequestException("Charging can only start after check-in (current status " + b.getStatus() + ")");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (!now.isBefore(b.getEndTime())) {
            throw new BadRequestException("The booked slot has already ended");
        }
        ChargingPoint point = pointRepository.findById(b.getPointId())
                .orElseThrow(() -> NotFoundException.of("Charging point", b.getPointId()));
        if (point.isOutOfService()) {
            throw new BadRequestException("Charging point " + point.getPointNumber() + " is out of service");
        }

        ChargingSession s = new ChargingSession();
        s.setStartedAt(now);
        s.setStartSocPercent(req != null && req.startSocPercent() != null
                ? req.startSocPercent() : ThreadLocalRandom.current().nextInt(15, 41));
        s.setTargetSocPercent(100);
        s.setBatteryCapacityKwh(req != null && req.batteryCapacityKwh() != null
                ? req.batteryCapacityKwh() : DEFAULT_CAPACITY_KWH);
        s.setPowerKw(point.getPowerKw());
        s.setSpeedFactor(calculator.defaultSpeed());
        b.setSession(s);
        b.setStatus(BookingStatus.CHARGING);
        Booking saved = bookingRepository.save(b);

        point.setStatus(PointStatus.OCCUPIED);
        pointRepository.save(point);
        notificationService.notify(b.getUserId(), NotificationType.CHARGING_STARTED, "Charging started",
                "Charging started at " + b.getStationName() + " (" + b.getPointNumber() + ", "
                        + point.getPowerKw() + " kW) from " + s.getStartSocPercent() + "% battery.", b.getId());
        return mapper.toResponse(saved);
    }

    /** Live session view; auto-completes the booking if the target has been reached. */
    public ChargingSessionResponse get(AuthUser user, String bookingId) {
        Booking b = load(user, bookingId);
        if (b.getSession() == null) {
            throw new NotFoundException("No charging session for this booking");
        }
        autoStopIfDue(b);
        return calculator.view(b.getSession());
    }

    public BookingResponse stop(AuthUser user, String bookingId) {
        Booking b = load(user, bookingId);
        if (b.getStatus() != BookingStatus.CHARGING || b.getSession() == null) {
            throw new BadRequestException("No active charging session (current status " + b.getStatus() + ")");
        }
        return mapper.toResponse(finish(b, LocalDateTime.now(clock), true));
    }

    /** Admin: bookings currently CHARGING with their live sessions. */
    public List<BookingResponse> activeSessions() {
        List<BookingResponse> result = new ArrayList<>();
        for (Booking b : bookingRepository.findByStatusOrderByStartTimeAsc(BookingStatus.CHARGING)) {
            if (!autoStopIfDue(b)) {
                result.add(mapper.toResponse(b));
            }
        }
        return result;
    }

    /** Scheduler: stops sessions whose target was reached or whose slot has ended. */
    public int autoStopSessions() {
        int n = 0;
        for (Booking b : bookingRepository.findByStatusOrderByStartTimeAsc(BookingStatus.CHARGING)) {
            if (autoStopIfDue(b)) {
                n++;
            }
        }
        if (n > 0) {
            log.info("Auto-stopped {} charging session(s)", n);
        }
        return n;
    }

    private boolean autoStopIfDue(Booking b) {
        if (b.getStatus() != BookingStatus.CHARGING || b.getSession() == null || !b.getSession().isActive()) {
            return false;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (calculator.isTargetReached(b.getSession()) || !now.isBefore(b.getEndTime())) {
            finish(b, now, true);
            return true;
        }
        return false;
    }

    /**
     * Ends the session: the end is the earliest of the requested time, the moment the target was reached
     * and the end of the slot. Energy is frozen, the booking becomes COMPLETED and the point AVAILABLE
     * (unless an admin has put it OUT_OF_SERVICE meanwhile).
     */
    Booking finish(Booking b, LocalDateTime requestedEnd, boolean notifyUser) {
        ChargingSession s = b.getSession();
        if (s != null && s.isActive()) {
            LocalDateTime end = requestedEnd;
            LocalDateTime reached = ChargingSessionCalculator.targetReachedAt(s);
            if (reached.isBefore(end)) {
                end = reached;
            }
            if (b.getEndTime().isBefore(end)) {
                end = b.getEndTime();
            }
            if (end.isBefore(s.getStartedAt())) {
                end = s.getStartedAt();
            }
            double energy = MoneyUtils.round2(ChargingSessionCalculator.energyAt(s, end));
            s.setEndedAt(end);
            s.setEnergyKwh(energy);
        }
        b.setStatus(BookingStatus.COMPLETED);
        Booking saved = bookingRepository.save(b);
        pointRepository.findById(b.getPointId()).ifPresent(p -> {
            if (p.getStatus() == PointStatus.OCCUPIED) {
                p.setStatus(PointStatus.AVAILABLE);
                pointRepository.save(p);
            }
        });
        if (notifyUser && s != null) {
            ChargingSessionResponse v = calculator.view(s);
            notificationService.notify(b.getUserId(), NotificationType.CHARGING_COMPLETED, "Charging completed",
                    String.format(Locale.ROOT, "Charging at %s finished: %.2f kWh delivered, battery at %d%%.",
                            b.getStationName(), v.energyKwh(), v.currentSocPercent()), b.getId());
        }
        return saved;
    }

    private Booking load(AuthUser user, String bookingId) {
        Booking b = bookingRepository.findById(bookingId).orElseThrow(() -> NotFoundException.of("Booking", bookingId));
        BookingService.checkAccess(user, b);
        return b;
    }
}
