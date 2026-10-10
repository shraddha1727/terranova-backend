package com.terranova.repository;

import com.terranova.model.Booking;
import com.terranova.model.BookingStatus;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BookingRepository extends MongoRepository<Booking, String> {

    List<Booking> findByUserIdOrderByStartTimeDesc(String userId);

    /**
     * Bookings on a point, in the given statuses, whose interval overlaps [start, end):
     * existing.startTime &lt; end AND existing.endTime &gt; start.
     */
    List<Booking> findByPointIdAndStatusInAndStartTimeLessThanAndEndTimeGreaterThan(
            String pointId, Collection<BookingStatus> statuses, LocalDateTime end, LocalDateTime start);

    boolean existsByStationId(String stationId);

    boolean existsByPointIdAndStatusInAndEndTimeAfter(
            String pointId, Collection<BookingStatus> statuses, LocalDateTime time);

    List<Booking> findTop5ByOrderByCreatedAtDesc();

    Optional<Booking> findByCheckInCode(String checkInCode);

    boolean existsByCheckInCode(String checkInCode);

    List<Booking> findByStatusOrderByStartTimeAsc(BookingStatus status);

    long countByStatus(BookingStatus status);

    /** Pending bookings created before the cutoff (expired). */
    List<Booking> findByStatusAndCreatedAtBefore(BookingStatus status, LocalDateTime cutoff);

    /** Bookings in the given statuses whose slot has ended. */
    List<Booking> findByStatusInAndEndTimeLessThanEqual(Collection<BookingStatus> statuses, LocalDateTime time);

    /** CONFIRMED bookings starting within (after, until) that have not been reminded yet. */
    List<Booking> findByStatusAndReminderSentFalseAndStartTimeBetween(
            BookingStatus status, LocalDateTime after, LocalDateTime until);
}
