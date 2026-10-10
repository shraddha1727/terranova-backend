package com.terranova.seed;

import com.terranova.model.Booking;
import com.terranova.model.BookingStatus;
import com.terranova.model.ChargingPoint;
import com.terranova.model.ChargingSession;
import com.terranova.model.Complaint;
import com.terranova.model.ComplaintStatus;
import com.terranova.model.ConnectorType;
import com.terranova.model.Feedback;
import com.terranova.model.Notification;
import com.terranova.model.NotificationType;
import com.terranova.model.Payment;
import com.terranova.model.PaymentMethod;
import com.terranova.model.PaymentStatus;
import com.terranova.model.PointStatus;
import com.terranova.model.Role;
import com.terranova.model.Station;
import com.terranova.model.StationStatus;
import com.terranova.model.User;
import com.terranova.repository.BookingRepository;
import com.terranova.repository.ChargingPointRepository;
import com.terranova.repository.ComplaintRepository;
import com.terranova.repository.FeedbackRepository;
import com.terranova.repository.NotificationRepository;
import com.terranova.repository.PaymentRepository;
import com.terranova.repository.StationRepository;
import com.terranova.repository.UserRepository;
import com.terranova.service.BookingService;
import com.terranova.service.ChargingSessionCalculator;
import com.terranova.service.CheckInCodeGenerator;
import com.terranova.service.WalletService;
import com.terranova.util.MoneyUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Seeds demo data on first start (only when the users collection is empty):
 * admin + demo user, 8 stations in Mumbai / Pune / Bengaluru / Delhi, charging points,
 * ~60 historical bookings with payments over the last 30 days, upcoming bookings,
 * feedback and complaints.
 */
@Component
@ConditionalOnProperty(name = "app.seed.enabled", havingValue = "true", matchIfMissing = true)
public class DataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);
    private static final int HISTORICAL_BOOKINGS = 60;

    private final UserRepository userRepository;
    private final StationRepository stationRepository;
    private final ChargingPointRepository pointRepository;
    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final FeedbackRepository feedbackRepository;
    private final ComplaintRepository complaintRepository;
    private final PasswordEncoder passwordEncoder;
    private final WalletService walletService;
    private final NotificationRepository notificationRepository;
    private final CheckInCodeGenerator codeGenerator;
    private final Clock clock;
    private final Set<String> usedCodes = new HashSet<>();

    private final Random random = new Random(2026);
    /** Links each seeded payment to its booking until the bookings are saved and have ids. */
    private final Map<Payment, Booking> paymentBooking = new IdentityHashMap<>();
    private int refCounter = 0;

    public DataSeeder(UserRepository userRepository, StationRepository stationRepository,
                      ChargingPointRepository pointRepository, BookingRepository bookingRepository,
                      PaymentRepository paymentRepository, FeedbackRepository feedbackRepository,
                      ComplaintRepository complaintRepository, PasswordEncoder passwordEncoder,
                      WalletService walletService, NotificationRepository notificationRepository,
                      CheckInCodeGenerator codeGenerator, Clock clock) {
        this.userRepository = userRepository;
        this.stationRepository = stationRepository;
        this.pointRepository = pointRepository;
        this.bookingRepository = bookingRepository;
        this.paymentRepository = paymentRepository;
        this.feedbackRepository = feedbackRepository;
        this.complaintRepository = complaintRepository;
        this.passwordEncoder = passwordEncoder;
        this.walletService = walletService;
        this.notificationRepository = notificationRepository;
        this.codeGenerator = codeGenerator;
        this.clock = clock;
    }

    @Override
    public void run(String... args) {
        if (userRepository.count() > 0) {
            log.info("Seed skipped: users collection is not empty");
            return;
        }
        LocalDateTime now = LocalDateTime.now(clock).withSecond(0).withNano(0);

        List<User> users = seedUsers(now);
        User demo = users.get(1);
        List<User> customers = users.subList(1, users.size());

        List<Station> stations = seedStations(now);
        List<ChargingPoint> points = seedPoints(stations, now);
        Map<String, Station> stationById = new HashMap<>();
        stations.forEach(s -> stationById.put(s.getId(), s));

        List<Booking> bookings = new ArrayList<>();
        List<Payment> payments = new ArrayList<>();
        seedHistory(now, demo, customers, points, stationById, bookings, payments);
        seedUpcoming(now, demo, customers, points, stationById, bookings, payments);
        Booking demoSoon = seedCheckInDemo(now, demo, points, stationById, bookings, payments);
        bookingRepository.saveAll(bookings);
        // payments need booking ids, which exist only after saving the bookings
        payments.forEach(p -> p.setBookingId(paymentBooking.get(p).getId()));
        paymentRepository.saveAll(payments);

        seedFeedback(now, customers, stations);
        seedComplaints(now, customers, stations);
        walletService.credit(demo.getId(), 500.0, "Welcome bonus", "WELCOME");
        seedNotifications(now, demo, bookings, demoSoon);

        log.info("Seeded {} users, {} stations, {} points, {} bookings, {} payments",
                users.size(), stations.size(), points.size(), bookings.size(), payments.size());
        log.info("Demo logins: admin@terranova.com / admin123, shraddha@terranova.com / shraddha123");
        log.info("Check-in demo: booking {} at {} {} starts {} - check-in code {}", demoSoon.getId(),
                demoSoon.getStationName(), demoSoon.getPointNumber(), demoSoon.getStartTime(), demoSoon.getCheckInCode());
    }

    // ------------------------------------------------------------------ users

    private List<User> seedUsers(LocalDateTime now) {
        List<User> users = new ArrayList<>();
        users.add(user("Terranova Admin", "admin@terranova.com", "admin123", "9800000001", null, Role.ADMIN, now.minusDays(60)));
        users.add(user("Shraddha", "shraddha@terranova.com", "shraddha123", "9876543210", "Tata Nexon EV", Role.USER, now.minusDays(45)));
        users.add(user("Priya Nair", "priya.nair@example.com", "password123", "9823456781", "MG ZS EV", Role.USER, now.minusDays(40)));
        users.add(user("Rahul Verma", "rahul.verma@example.com", "password123", "9812345670", "Hyundai Kona Electric", Role.USER, now.minusDays(38)));
        users.add(user("Sneha Iyer", "sneha.iyer@example.com", "password123", "9845012345", "Tata Tiago EV", Role.USER, now.minusDays(35)));
        users.add(user("Vikram Singh", "vikram.singh@example.com", "password123", "9810098100", "Mahindra XUV400", Role.USER, now.minusDays(33)));
        users.add(user("Ananya Rao", "ananya.rao@example.com", "password123", "9900123456", "BYD Atto 3", Role.USER, now.minusDays(31)));
        users.add(user("Karan Malhotra", "karan.malhotra@example.com", "password123", "9958001122", "Ather 450X", Role.USER, now.minusDays(30)));
        return userRepository.saveAll(users);
    }

    private User user(String name, String email, String password, String phone, String vehicle, Role role,
                      LocalDateTime createdAt) {
        User u = new User();
        u.setName(name);
        u.setEmail(email);
        u.setPasswordHash(passwordEncoder.encode(password));
        u.setPhone(phone);
        u.setVehicleType(vehicle);
        u.setRole(role);
        u.setActive(true);
        u.setCreatedAt(createdAt);
        return u;
    }

    // ------------------------------------------------------------------ stations & points

    private List<Station> seedStations(LocalDateTime now) {
        List<Station> s = new ArrayList<>();
        s.add(station("Terranova Hub – Andheri", "Link Road, Andheri West", "Mumbai", 19.1364, 72.8296,
                18.0, 120.0, StationStatus.ACTIVE, "06:00-23:00", List.of("Cafe", "Restroom", "WiFi", "Parking"), now));
        s.add(station("Terranova BKC Power Plaza", "G Block, Bandra Kurla Complex, Bandra East", "Mumbai", 19.0660, 72.8686,
                20.0, 150.0, StationStatus.ACTIVE, "00:00-24:00", List.of("Lounge", "Restroom", "WiFi", "Parking", "Security"), now));
        s.add(station("Terranova Hinjewadi IT Park", "Phase 1, Rajiv Gandhi Infotech Park, Hinjewadi", "Pune", 18.5913, 73.7389,
                16.0, 100.0, StationStatus.ACTIVE, "07:00-22:00", List.of("Cafe", "Parking", "WiFi"), now));
        s.add(station("Terranova Koregaon Park", "North Main Road, Koregaon Park", "Pune", 18.5362, 73.8940,
                17.0, 110.0, StationStatus.MAINTENANCE, "08:00-22:00", List.of("Restroom", "Parking"), now));
        s.add(station("Terranova Koramangala Hub", "80 Feet Road, Koramangala 4th Block", "Bengaluru", 12.9352, 77.6245,
                17.5, 115.0, StationStatus.ACTIVE, "06:00-23:00", List.of("Cafe", "Restroom", "WiFi", "Parking"), now));
        s.add(station("Terranova Whitefield Tech Charge", "ITPL Main Road, Whitefield", "Bengaluru", 12.9698, 77.7500,
                16.5, 105.0, StationStatus.ACTIVE, "00:00-24:00", List.of("Food Court", "Restroom", "Parking", "Security"), now));
        s.add(station("Terranova Connaught Place", "Block A, Inner Circle, Connaught Place", "Delhi", 28.6315, 77.2167,
                19.0, 130.0, StationStatus.ACTIVE, "07:00-23:00", List.of("Cafe", "Restroom", "WiFi"), now));
        s.add(station("Terranova Saket Select", "Press Enclave Marg, near Select Citywalk, Saket", "Delhi", 28.5286, 77.2190,
                18.0, 125.0, StationStatus.ACTIVE, "08:00-23:00", List.of("Mall Access", "Restroom", "Parking", "WiFi"), now));
        return stationRepository.saveAll(s);
    }

    private Station station(String name, String address, String city, double lat, double lng, double perKwh,
                            double perHour, StationStatus status, String hours, List<String> amenities,
                            LocalDateTime now) {
        Station st = new Station();
        st.setName(name);
        st.setAddress(address);
        st.setCity(city);
        st.setLatitude(lat);
        st.setLongitude(lng);
        st.setPricePerKwh(perKwh);
        st.setPricePerHour(perHour);
        st.setStatus(status);
        st.setOpeningHours(hours);
        st.setAmenities(amenities);
        st.setImageUrl(null);
        st.setCreatedAt(now.minusDays(90));
        return st;
    }

    private List<ChargingPoint> seedPoints(List<Station> stations, LocalDateTime now) {
        Object[][][] layouts = {
                {{ConnectorType.CCS2, 60.0}, {ConnectorType.CCS2, 30.0}, {ConnectorType.TYPE2, 22.0}, {ConnectorType.BHARAT_AC, 3.3}},
                {{ConnectorType.CCS2, 120.0}, {ConnectorType.CCS2, 60.0}, {ConnectorType.CHADEMO, 50.0}, {ConnectorType.TYPE2, 22.0}, {ConnectorType.BHARAT_DC, 15.0}},
                {{ConnectorType.CCS2, 60.0}, {ConnectorType.TYPE2, 22.0}, {ConnectorType.BHARAT_DC, 15.0}, {ConnectorType.BHARAT_AC, 10.0}},
                {{ConnectorType.CCS2, 30.0}, {ConnectorType.TYPE2, 7.4}, {ConnectorType.BHARAT_AC, 3.3}},
                {{ConnectorType.CCS2, 60.0}, {ConnectorType.CCS2, 60.0}, {ConnectorType.GBT, 60.0}, {ConnectorType.TYPE2, 22.0}},
                {{ConnectorType.CCS2, 150.0}, {ConnectorType.CCS2, 60.0}, {ConnectorType.CHADEMO, 50.0}, {ConnectorType.TYPE2, 22.0}, {ConnectorType.BHARAT_AC, 10.0}},
                {{ConnectorType.CCS2, 60.0}, {ConnectorType.TYPE2, 22.0}, {ConnectorType.BHARAT_DC, 15.0}},
                {{ConnectorType.CCS2, 60.0}, {ConnectorType.CCS2, 30.0}, {ConnectorType.CHADEMO, 50.0}, {ConnectorType.TYPE2, 11.0}},
        };
        List<ChargingPoint> points = new ArrayList<>();
        for (int i = 0; i < stations.size(); i++) {
            Station st = stations.get(i);
            for (int j = 0; j < layouts[i].length; j++) {
                ChargingPoint p = new ChargingPoint();
                p.setStationId(st.getId());
                p.setPointNumber("P" + (j + 1));
                p.setConnectorType((ConnectorType) layouts[i][j][0]);
                p.setPowerKw((Double) layouts[i][j][1]);
                p.setStatus(PointStatus.AVAILABLE);
                p.setCreatedAt(now.minusDays(90));
                points.add(p);
            }
        }
        // some realistic variety
        points.get(1).setStatus(PointStatus.OCCUPIED);               // Andheri P2
        points.get(8).setStatus(PointStatus.OUT_OF_SERVICE);         // BKC P5
        points.stream().filter(p -> p.getStationId().equals(stations.get(3).getId()))
                .forEach(p -> p.setStatus(PointStatus.OUT_OF_SERVICE)); // Koregaon Park under maintenance
        points.get(points.size() - 1).setStatus(PointStatus.OCCUPIED); // Saket P4
        return pointRepository.saveAll(points);
    }

    // ------------------------------------------------------------------ bookings & payments

    private void seedHistory(LocalDateTime now, User demo, List<User> customers, List<ChargingPoint> points,
                             Map<String, Station> stationById, List<Booking> bookings, List<Payment> payments) {
        int[] durations = {30, 45, 60, 60, 90, 90, 120};
        int created = 0;
        int attempts = 0;
        while (created < HISTORICAL_BOOKINGS && attempts++ < 1000) {
            ChargingPoint point = points.get(random.nextInt(points.size()));
            LocalDate day = now.toLocalDate().minusDays(1 + random.nextInt(29));
            LocalDateTime start = day.atTime(7 + random.nextInt(14), random.nextBoolean() ? 0 : 30);
            int duration = durations[random.nextInt(durations.length)];
            LocalDateTime end = start.plusMinutes(duration);
            if (clashes(bookings, point.getId(), start, end)) {
                continue;
            }
            User u = random.nextInt(10) < 3 ? demo : customers.get(1 + random.nextInt(customers.size() - 1));
            Station st = stationById.get(point.getStationId());
            Booking b = booking(u, st, point, start, duration, start.minusHours(2 + random.nextInt(70)));

            int roll = random.nextInt(100);
            if (roll < 84) {
                b.setStatus(BookingStatus.COMPLETED);
                b.setPaymentStatus(PaymentStatus.SUCCESS);
                payments.add(payment(b, PaymentStatus.SUCCESS));
                addCompletedSession(b, point);
            } else if (roll < 92) {
                b.setStatus(BookingStatus.CANCELLED);
                b.setPaymentStatus(PaymentStatus.REFUNDED);
                payments.add(payment(b, PaymentStatus.REFUNDED));
            } else {
                b.setStatus(BookingStatus.CANCELLED);
                b.setPaymentStatus(PaymentStatus.PENDING);
            }
            bookings.add(b);
            created++;
        }
    }

    private void seedUpcoming(LocalDateTime now, User demo, List<User> customers, List<ChargingPoint> points,
                              Map<String, Station> stationById, List<Booking> bookings, List<Payment> payments) {
        LocalDate today = now.toLocalDate();
        Object[][] plan = {
                // user, pointIndex, daysAhead, hour, minute, duration
                {demo, 0, 1, 10, 0, 60},
                {demo, 18, 2, 18, 0, 90},
                {demo, 27, 4, 9, 30, 120},
                {customers.get(1), 0, 1, 12, 0, 45},
                {customers.get(2), 4, 1, 15, 0, 60},
                {customers.get(3), 22, 3, 8, 0, 90},
        };
        for (Object[] row : plan) {
            User u = (User) row[0];
            ChargingPoint point = points.get((Integer) row[1]);
            LocalDateTime start = today.plusDays((Integer) row[2]).atTime((Integer) row[3], (Integer) row[4]);
            Booking b = booking(u, stationById.get(point.getStationId()), point, start, (Integer) row[5],
                    now.minusHours(1 + random.nextInt(20)));
            b.setStatus(BookingStatus.CONFIRMED);
            b.setPaymentStatus(PaymentStatus.SUCCESS);
            bookings.add(b);
            payments.add(payment(b, PaymentStatus.SUCCESS));
        }
    }

    private static boolean clashes(List<Booking> existing, String pointId, LocalDateTime start, LocalDateTime end) {
        return existing.stream().anyMatch(b -> b.getPointId().equals(pointId) && b.overlaps(start, end));
    }

    private Booking booking(User u, Station st, ChargingPoint p, LocalDateTime start, int duration,
                            LocalDateTime createdAt) {
        Booking b = new Booking();
        b.setUserId(u.getId());
        b.setUserName(u.getName());
        b.setUserEmail(u.getEmail());
        b.setStationId(st.getId());
        b.setStationName(st.getName());
        b.setPointId(p.getId());
        b.setPointNumber(p.getPointNumber());
        b.setConnectorType(p.getConnectorType());
        b.setStartTime(start);
        b.setEndTime(start.plusMinutes(duration));
        b.setDurationMinutes(duration);
        b.setAmount(BookingService.calculateAmount(st.getPricePerHour(), duration));
        b.setCreatedAt(createdAt);
        b.setCheckInCode(uniqueCode());
        return b;
    }

    private Payment payment(Booking b, PaymentStatus status) {
        PaymentMethod[] methods = {PaymentMethod.UPI, PaymentMethod.UPI, PaymentMethod.CARD};
        Payment p = new Payment();
        p.setUserId(b.getUserId());
        p.setUserName(b.getUserName());
        p.setStationId(b.getStationId());
        p.setStationName(b.getStationName());
        p.setAmount(b.getAmount());
        p.setMethod(methods[random.nextInt(methods.length)]);
        LocalDateTime paidAt = b.getCreatedAt().plusMinutes(2 + random.nextInt(8));
        p.setPaymentDate(paidAt);
        p.setCreatedAt(paidAt);
        p.setStatus(status);
        p.setTransactionRef(seedRef(paidAt));
        paymentBooking.put(p, b);
        b.setPaymentMethod(p.getMethod());
        return p;
    }

    /** One CONFIRMED booking for the demo user starting ~10 minutes after start-up, so QR check-in can be shown at once. */
    private Booking seedCheckInDemo(LocalDateTime now, User demo, List<ChargingPoint> points,
                                    Map<String, Station> stationById, List<Booking> bookings, List<Payment> payments) {
        ChargingPoint point = points.get(2); // Andheri P3 (TYPE2 22 kW), no other booking today
        Booking b = booking(demo, stationById.get(point.getStationId()), point, now.plusMinutes(10), 60,
                now.minusMinutes(30));
        b.setStatus(BookingStatus.CONFIRMED);
        b.setPaymentStatus(PaymentStatus.SUCCESS);
        bookings.add(b);
        payments.add(payment(b, PaymentStatus.SUCCESS));
        return b;
    }

    /** Historical sessions so invoices show the energy delivered (real-time speed, factor 1). */
    private void addCompletedSession(Booking b, ChargingPoint point) {
        ChargingSession s = new ChargingSession();
        s.setStartedAt(b.getStartTime().plusMinutes(2));
        s.setStartSocPercent(15 + random.nextInt(26));
        s.setTargetSocPercent(100);
        s.setBatteryCapacityKwh(new double[]{30.2, 40.5, 50.3, 60.5}[random.nextInt(4)]);
        s.setPowerKw(point.getPowerKw());
        s.setSpeedFactor(1.0);
        LocalDateTime end = ChargingSessionCalculator.targetReachedAt(s);
        if (end.isAfter(b.getEndTime())) {
            end = b.getEndTime();
        }
        s.setEnergyKwh(MoneyUtils.round2(ChargingSessionCalculator.energyAt(s, end)));
        s.setEndedAt(end);
        b.setSession(s);
        b.setCheckedInAt(b.getStartTime().minusMinutes(3));
    }

    private String uniqueCode() {
        String code;
        do {
            code = codeGenerator.random();
        } while (!usedCodes.add(code));
        return code;
    }

    private void seedNotifications(LocalDateTime now, User demo, List<Booking> bookings, Booking demoSoon) {
        List<Notification> list = new ArrayList<>();
        list.add(notification(demo, NotificationType.WALLET, "Welcome to Terranova!",
                "Rs. 500.00 welcome bonus has been added to your wallet.", null, now.minusDays(45), true));
        bookings.stream()
                .filter(b -> b.getUserId().equals(demo.getId()) && b.getStatus() == BookingStatus.COMPLETED)
                .limit(2)
                .forEach(b -> list.add(notification(demo, NotificationType.CHARGING_COMPLETED, "Charging completed",
                        String.format(Locale.ROOT, "Charging at %s finished: %.2f kWh delivered.",
                                b.getStationName(), b.getSession().getEnergyKwh()),
                        b.getId(), b.getEndTime(), true)));
        list.add(notification(demo, NotificationType.COMPLAINT_UPDATE, "Complaint updated",
                "Your complaint \"Connector not locking\" is now IN_PROGRESS. Response from Terranova: "
                        + "Our technician is scheduled to inspect P3 tomorrow.", null, now.minusDays(2), false));
        list.add(notification(demo, NotificationType.PAYMENT_SUCCESS, "Payment successful",
                String.format(Locale.ROOT, "Rs. %.2f paid. Your slot at %s (%s) today at %s is confirmed. Check-in code: %s.",
                        demoSoon.getAmount(), demoSoon.getStationName(), demoSoon.getPointNumber(),
                        demoSoon.getStartTime().toLocalTime(), demoSoon.getCheckInCode()),
                demoSoon.getId(), now.minusMinutes(28), false));
        notificationRepository.saveAll(list);
    }

    private Notification notification(User u, NotificationType type, String title, String message, String bookingId,
                                      LocalDateTime at, boolean read) {
        Notification n = new Notification();
        n.setUserId(u.getId());
        n.setType(type);
        n.setTitle(title);
        n.setMessage(message);
        n.setBookingId(bookingId);
        n.setRead(read);
        n.setCreatedAt(at);
        return n;
    }

    private String seedRef(LocalDateTime when) {
        String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        StringBuilder sb = new StringBuilder("TNV-")
                .append(when.format(DateTimeFormatter.BASIC_ISO_DATE)).append('-');
        for (int i = 0; i < 5; i++) {
            sb.append(alphabet.charAt(random.nextInt(alphabet.length())));
        }
        sb.append(alphabet.charAt(refCounter++ % alphabet.length()));
        return sb.toString();
    }

    // ------------------------------------------------------------------ feedback & complaints

    private void seedFeedback(LocalDateTime now, List<User> customers, List<Station> stations) {
        Object[][] rows = {
                {0, 0, 5, "Fast charging and the cafe is a nice touch while waiting."},
                {1, 0, 4, "Good location, parking can get crowded in the evening."},
                {2, 1, 5, "120 kW charger topped up my car in no time. Excellent!"},
                {3, 1, 4, "Clean lounge, slightly expensive but worth it."},
                {4, 2, 4, "Convenient for office-goers in Hinjewadi."},
                {5, 2, 3, "One of the chargers was slow, staff helped though."},
                {6, 4, 5, "Best charging experience in Koramangala."},
                {0, 4, 4, "Smooth booking through the app."},
                {1, 5, 5, "24x7 availability is a lifesaver after late shifts."},
                {2, 6, 4, "Central location, easy to reach from the metro."},
                {3, 7, 5, "Charge while shopping at Select Citywalk. Perfect."},
                {4, 3, 2, "Station was under maintenance when I arrived."},
        };
        List<Feedback> list = new ArrayList<>();
        for (int i = 0; i < rows.length; i++) {
            User u = customers.get((Integer) rows[i][0]);
            Station s = stations.get((Integer) rows[i][1]);
            Feedback f = new Feedback();
            f.setUserId(u.getId());
            f.setUserName(u.getName());
            f.setStationId(s.getId());
            f.setStationName(s.getName());
            f.setRating((Integer) rows[i][2]);
            f.setComments((String) rows[i][3]);
            f.setCreatedAt(now.minusDays(25 - 2L * i).minusHours(i));
            list.add(f);
        }
        feedbackRepository.saveAll(list);
    }

    private void seedComplaints(LocalDateTime now, List<User> customers, List<Station> stations) {
        List<Complaint> list = new ArrayList<>();
        list.add(complaint(customers.get(0), stations.get(1), "Connector not locking",
                "The CHAdeMO connector at P3 did not lock properly and the session stopped twice.",
                ComplaintStatus.IN_PROGRESS, "Our technician is scheduled to inspect P3 tomorrow.", now.minusDays(3)));
        list.add(complaint(customers.get(1), null, "Charged twice for one booking",
                "My UPI account shows two debits for the same booking.",
                ComplaintStatus.OPEN, null, now.minusDays(1)));
        list.add(complaint(customers.get(2), stations.get(3), "Station closed without notice",
                "Koregaon Park station was closed when I arrived although the app showed it open.",
                ComplaintStatus.RESOLVED, "Sorry for the trouble. The station is now marked as under maintenance in the app.",
                now.minusDays(10)));
        list.add(complaint(customers.get(3), stations.get(6), "Parking blocked by ICE vehicle",
                "A petrol car was parked in the EV bay at P2.",
                ComplaintStatus.CLOSED, "Security has been instructed to keep EV bays clear.", now.minusDays(18)));
        list.add(complaint(customers.get(4), stations.get(4), "Screen not working",
                "The display on P4 is blank, could not see charging progress.",
                ComplaintStatus.OPEN, null, now.minusHours(6)));
        complaintRepository.saveAll(list);
    }

    private Complaint complaint(User u, Station s, String subject, String description, ComplaintStatus status,
                                String response, LocalDateTime createdAt) {
        Complaint c = new Complaint();
        c.setUserId(u.getId());
        c.setUserName(u.getName());
        if (s != null) {
            c.setStationId(s.getId());
            c.setStationName(s.getName());
        }
        c.setSubject(subject);
        c.setDescription(description);
        c.setStatus(status);
        c.setAdminResponse(response);
        c.setCreatedAt(createdAt);
        c.setUpdatedAt(response == null ? createdAt : createdAt.plusDays(1));
        return c;
    }
}
