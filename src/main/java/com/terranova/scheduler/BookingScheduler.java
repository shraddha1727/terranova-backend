package com.terranova.scheduler;

import com.terranova.service.BookingService;
import com.terranova.service.ChargingSessionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Background housekeeping for bookings and charging sessions, runs every minute. */
@Component
public class BookingScheduler {

    private static final Logger log = LoggerFactory.getLogger(BookingScheduler.class);

    private final BookingService bookingService;
    private final ChargingSessionService sessionService;

    public BookingScheduler(BookingService bookingService, ChargingSessionService sessionService) {
        this.bookingService = bookingService;
        this.sessionService = sessionService;
    }

    @Scheduled(fixedRateString = "${app.scheduler.rate-ms:60000}", initialDelayString = "${app.scheduler.initial-delay-ms:15000}")
    public void run() {
        // order matters: stop sessions (CHARGING -> COMPLETED) before completing un-started slots
        safely("charging auto-stop", sessionService::autoStopSessions);
        safely("pending expiry", bookingService::expireStalePendingBookings);
        safely("slot completion", bookingService::completeFinishedBookings);
        safely("30-minute reminders", bookingService::sendReminders);
    }

    private void safely(String job, Runnable task) {
        try {
            task.run();
        } catch (RuntimeException e) {
            log.warn("Scheduled job '{}' failed: {}", job, e.getMessage());
        }
    }
}
