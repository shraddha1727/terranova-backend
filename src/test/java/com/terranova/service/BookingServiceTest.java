package com.terranova.service;

import com.terranova.dto.request.BookingRequest;
import com.terranova.dto.response.BookingResponse;
import com.terranova.exception.BadRequestException;
import com.terranova.exception.ConflictException;
import com.terranova.exception.ForbiddenException;
import com.terranova.exception.NotFoundException;
import com.terranova.model.Booking;
import com.terranova.model.BookingStatus;
import com.terranova.model.ChargingPoint;
import com.terranova.model.ConnectorType;
import com.terranova.model.NotificationType;
import com.terranova.model.PaymentStatus;
import com.terranova.model.PointStatus;
import com.terranova.model.Role;
import com.terranova.model.Station;
import com.terranova.model.StationStatus;
import com.terranova.model.User;
import com.terranova.repository.BookingRepository;
import com.terranova.repository.ChargingPointRepository;
import com.terranova.repository.StationRepository;
import com.terranova.repository.UserRepository;
import com.terranova.security.AuthUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 9, 12, 0);

    @Mock BookingRepository bookingRepository;
    @Mock ChargingPointRepository pointRepository;
    @Mock StationRepository stationRepository;
    @Mock UserRepository userRepository;
    @Mock RefundService refundService;
    @Mock NotificationService notificationService;
    @Mock ChargingSessionService sessionService;
    @Mock CheckInCodeGenerator codeGenerator;
    @Mock MongoTemplate mongoTemplate;

    private BookingService service;
    private ChargingPoint point;
    private Station station;
    private User user;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE);
        BookingMapper mapper = new BookingMapper(new ChargingSessionCalculator(clock, 10));
        service = new BookingService(bookingRepository, pointRepository, stationRepository, userRepository,
                refundService, notificationService, sessionService, codeGenerator, mapper, mongoTemplate, clock);

        station = new Station();
        station.setId("s1");
        station.setName("Terranova Hub - Andheri");
        station.setPricePerHour(120.0);
        station.setStatus(StationStatus.ACTIVE);

        point = new ChargingPoint();
        point.setId("p1");
        point.setStationId("s1");
        point.setPointNumber("P1");
        point.setConnectorType(ConnectorType.CCS2);
        point.setStatus(PointStatus.AVAILABLE);

        user = new User();
        user.setId("u1");
        user.setName("Aryan");
        user.setEmail("a@b.com");
        user.setRole(Role.USER);
    }

    private void stubLookups() {
        lenient().when(pointRepository.findById("p1")).thenReturn(Optional.of(point));
        lenient().when(stationRepository.findById("s1")).thenReturn(Optional.of(station));
        lenient().when(userRepository.findById("u1")).thenReturn(Optional.of(user));
        lenient().when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(codeGenerator.next()).thenReturn("ABCD2345");
    }

    private Booking existing(BookingStatus status, LocalDateTime start, int minutes, LocalDateTime createdAt) {
        Booking b = new Booking();
        b.setId("b-existing");
        b.setUserId("u2");
        b.setPointId("p1");
        b.setStartTime(start);
        b.setEndTime(start.plusMinutes(minutes));
        b.setDurationMinutes(minutes);
        b.setStatus(status);
        b.setCreatedAt(createdAt);
        return b;
    }

    private void existingOnPoint(Booking... bookings) {
        when(bookingRepository.findByPointIdAndStatusInAndStartTimeLessThanAndEndTimeGreaterThan(
                eq("p1"), anyCollection(), any(), any())).thenReturn(List.of(bookings));
    }

    @Nested
    class Create {

        @Test
        void createsPendingBookingWithCalculatedAmountCodeAndNotification() {
            stubLookups();
            BookingResponse res = service.create("u1",
                    new BookingRequest("p1", NOW.plusDays(1).withHour(14), 90));

            assertThat(res.status()).isEqualTo(BookingStatus.PENDING_PAYMENT);
            assertThat(res.paymentStatus()).isEqualTo(PaymentStatus.PENDING);
            assertThat(res.amount()).isEqualTo(180.0);
            assertThat(res.endTime()).isEqualTo(NOW.plusDays(1).withHour(15).withMinute(30));
            assertThat(res.checkInCode()).isEqualTo("ABCD2345");
            assertThat(res.session()).isNull();
            verify(notificationService).notify(eq("u1"), eq(NotificationType.BOOKING_CREATED), anyString(),
                    anyString(), any());
        }

        @Test
        void amountIsRoundedToTwoDecimals() {
            assertThat(BookingService.calculateAmount(99.99, 45)).isEqualTo(74.99);
            assertThat(BookingService.calculateAmount(115.0, 45)).isEqualTo(86.25);
            assertThat(BookingService.calculateAmount(17.77, 30)).isEqualTo(8.89);
        }

        @Test
        void overlappingConfirmedBookingIsConflict() {
            stubLookups();
            LocalDateTime start = NOW.plusDays(1).withHour(14);
            existingOnPoint(existing(BookingStatus.CONFIRMED, start.plusMinutes(30), 60, NOW.minusDays(1)));

            assertThatThrownBy(() -> service.create("u1", new BookingRequest("p1", start, 60)))
                    .isInstanceOf(ConflictException.class)
                    .hasMessage("Slot already booked");
            verify(bookingRepository, never()).save(any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"CHECKED_IN", "CHARGING"})
        void checkedInAndChargingBookingsAlsoOccupyTheSlot(String status) {
            stubLookups();
            LocalDateTime start = NOW.plusHours(1);
            existingOnPoint(existing(BookingStatus.valueOf(status), start.minusMinutes(30), 60, NOW.minusDays(1)));
            assertThatThrownBy(() -> service.create("u1", new BookingRequest("p1", start, 60)))
                    .isInstanceOf(ConflictException.class);
        }

        @Test
        void freshPendingBookingAlsoBlocksTheSlot() {
            stubLookups();
            LocalDateTime start = NOW.plusDays(1).withHour(14);
            existingOnPoint(existing(BookingStatus.PENDING_PAYMENT, start, 60, NOW.minusMinutes(5)));
            assertThatThrownBy(() -> service.create("u1", new BookingRequest("p1", start, 60)))
                    .isInstanceOf(ConflictException.class);
        }

        @Test
        void expiredPendingBookingDoesNotBlockTheSlot() {
            stubLookups();
            LocalDateTime start = NOW.plusDays(1).withHour(14);
            existingOnPoint(existing(BookingStatus.PENDING_PAYMENT, start, 60, NOW.minusMinutes(16)));
            assertThat(service.create("u1", new BookingRequest("p1", start, 60)).amount()).isEqualTo(120.0);
        }

        @Test
        void adjacentBookingIsNotAConflict() {
            stubLookups();
            LocalDateTime start = NOW.plusDays(1).withHour(14);
            existingOnPoint(existing(BookingStatus.CONFIRMED, start.minusHours(1), 60, NOW.minusDays(1)));
            assertThat(service.create("u1", new BookingRequest("p1", start, 60)).status())
                    .isEqualTo(BookingStatus.PENDING_PAYMENT);
        }

        @ParameterizedTest
        @ValueSource(ints = {20, 50, 245, 300, 0})
        void rejectsInvalidDurations(int minutes) {
            assertThatThrownBy(() -> service.create("u1", new BookingRequest("p1", NOW.plusDays(1), minutes)))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("Duration");
        }

        @Test
        void rejectsStartTimeInThePast() {
            assertThatThrownBy(() -> service.create("u1", new BookingRequest("p1", NOW.minusMinutes(1), 60)))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("future");
        }

        @Test
        void rejectsOutOfServicePoint() {
            stubLookups();
            point.setStatus(PointStatus.OUT_OF_SERVICE);
            assertThatThrownBy(() -> service.create("u1", new BookingRequest("p1", NOW.plusDays(1), 60)))
                    .isInstanceOf(BadRequestException.class);
        }

        @Test
        void rejectsStationNotActive() {
            stubLookups();
            station.setStatus(StationStatus.MAINTENANCE);
            assertThatThrownBy(() -> service.create("u1", new BookingRequest("p1", NOW.plusDays(1), 60)))
                    .isInstanceOf(BadRequestException.class);
        }
    }

    @Nested
    class Cancel {

        private final AuthUser owner = new AuthUser("u1", "a@b.com", Role.USER);

        private Booking ownBooking(BookingStatus status, PaymentStatus paymentStatus, LocalDateTime start) {
            Booking b = existing(status, start, 60, NOW.minusMinutes(5));
            b.setId("b1");
            b.setUserId("u1");
            b.setPaymentStatus(paymentStatus);
            b.setAmount(120.0);
            when(bookingRepository.findById("b1")).thenReturn(Optional.of(b));
            return b;
        }

        @Test
        void cancelsPaidBookingAndRoutesRefund() {
            Booking b = ownBooking(BookingStatus.CONFIRMED, PaymentStatus.SUCCESS, NOW.plusHours(2));
            when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));

            BookingResponse res = service.cancel(owner, "b1");

            assertThat(res.status()).isEqualTo(BookingStatus.CANCELLED);
            verify(refundService).refund(b);
            verify(notificationService).notify(eq("u1"), eq(NotificationType.BOOKING_CANCELLED), anyString(),
                    anyString(), eq("b1"));
        }

        @Test
        void cannotCancelWithin30MinutesOfStart() {
            ownBooking(BookingStatus.CONFIRMED, PaymentStatus.SUCCESS, NOW.plusMinutes(30));
            assertThatThrownBy(() -> service.cancel(owner, "b1"))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("30 minutes");
            verify(refundService, never()).refund(any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"COMPLETED", "CHECKED_IN", "CHARGING", "CANCELLED"})
        void cannotCancelOtherStatuses(String status) {
            ownBooking(BookingStatus.valueOf(status), PaymentStatus.SUCCESS, NOW.plusHours(3));
            assertThatThrownBy(() -> service.cancel(owner, "b1")).isInstanceOf(BadRequestException.class);
        }

        @Test
        void cannotCancelSomeoneElsesBooking() {
            ownBooking(BookingStatus.CONFIRMED, PaymentStatus.SUCCESS, NOW.plusHours(3));
            AuthUser stranger = new AuthUser("u9", "x@y.com", Role.USER);
            assertThatThrownBy(() -> service.cancel(stranger, "b1")).isInstanceOf(ForbiddenException.class);
        }

        @Test
        void adminCanCancelAnyBooking() {
            ownBooking(BookingStatus.PENDING_PAYMENT, PaymentStatus.PENDING, NOW.plusHours(3));
            when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));
            AuthUser admin = new AuthUser("admin", "admin@terranova.com", Role.ADMIN);
            assertThat(service.cancel(admin, "b1").status()).isEqualTo(BookingStatus.CANCELLED);
        }
    }

    @Nested
    class CheckIn {

        private Booking confirmed(LocalDateTime start) {
            Booking b = existing(BookingStatus.CONFIRMED, start, 60, NOW.minusDays(1));
            b.setId("b1");
            b.setUserId("u1");
            b.setCheckInCode("QWER5678");
            lenient().when(bookingRepository.findByCheckInCode("QWER5678")).thenReturn(Optional.of(b));
            lenient().when(bookingRepository.findById("b1")).thenReturn(Optional.of(b));
            lenient().when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));
            return b;
        }

        @Test
        void windowIsFrom15MinutesBeforeStartUntilEnd() {
            Booking b = existing(BookingStatus.CONFIRMED, NOW, 60, NOW);
            assertThat(b.isWithinCheckInWindow(NOW.minusMinutes(16), 15)).isFalse();
            assertThat(b.isWithinCheckInWindow(NOW.minusMinutes(15), 15)).isTrue();
            assertThat(b.isWithinCheckInWindow(NOW.plusMinutes(59), 15)).isTrue();
            assertThat(b.isWithinCheckInWindow(NOW.plusMinutes(60), 15)).isFalse();
        }

        @Test
        void adminCheckInWithinWindowSucceeds() {
            confirmed(NOW.plusMinutes(10));
            BookingResponse res = service.adminCheckIn("qwer5678 ");
            assertThat(res.status()).isEqualTo(BookingStatus.CHECKED_IN);
            assertThat(res.checkedInAt()).isEqualTo(NOW);
            verify(notificationService).notify(eq("u1"), eq(NotificationType.CHECKED_IN), anyString(), anyString(), eq("b1"));
        }

        @Test
        void tooEarlyIsRejected() {
            confirmed(NOW.plusMinutes(16));
            assertThatThrownBy(() -> service.adminCheckIn("QWER5678"))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("opens at");
        }

        @Test
        void afterSlotEndIsRejected() {
            confirmed(NOW.minusMinutes(60));
            assertThatThrownBy(() -> service.adminCheckIn("QWER5678"))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("closed");
        }

        @Test
        void notConfirmedIsRejectedWithCurrentStatus() {
            confirmed(NOW.plusMinutes(5)).setStatus(BookingStatus.PENDING_PAYMENT);
            assertThatThrownBy(() -> service.adminCheckIn("QWER5678"))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("PENDING_PAYMENT");
        }

        @Test
        void unknownCodeIs404() {
            when(bookingRepository.findByCheckInCode("NOPE0000")).thenReturn(Optional.empty());
            assertThatThrownBy(() -> service.adminCheckIn("NOPE0000")).isInstanceOf(NotFoundException.class);
        }

        @Test
        void userCheckInRequiresTheBookingsOwnCode() {
            confirmed(NOW.plusMinutes(5));
            AuthUser owner = new AuthUser("u1", "a@b.com", Role.USER);
            assertThatThrownBy(() -> service.userCheckIn(owner, "b1", "WRONG123"))
                    .isInstanceOf(BadRequestException.class);
            assertThat(service.userCheckIn(owner, "b1", "QWER5678").status()).isEqualTo(BookingStatus.CHECKED_IN);
        }
    }

    @Test
    void myBookingsRejectsUnknownType() {
        assertThatThrownBy(() -> service.myBookings("u1", "weird")).isInstanceOf(BadRequestException.class);
    }
}
