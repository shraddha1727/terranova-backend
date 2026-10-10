package com.terranova.service;

import com.terranova.dto.request.MockPaymentRequest;
import com.terranova.dto.request.PaymentRequests.RazorpayVerifyRequest;
import com.terranova.dto.request.PaymentRequests.TopupVerifyRequest;
import com.terranova.dto.response.GatewayResponses.PaymentConfigResponse;
import com.terranova.dto.response.GatewayResponses.Prefill;
import com.terranova.dto.response.GatewayResponses.RazorpayOrderResponse;
import com.terranova.dto.response.GatewayResponses.WalletTopupResponse;
import com.terranova.dto.response.GatewayResponses.WalletTransactionResponse;
import com.terranova.dto.response.PageResponse;
import com.terranova.dto.response.PaymentResponse;
import com.terranova.exception.BadRequestException;
import com.terranova.exception.ForbiddenException;
import com.terranova.exception.NotFoundException;
import com.terranova.exception.ServiceUnavailableException;
import com.terranova.model.Booking;
import com.terranova.model.BookingStatus;
import com.terranova.model.GatewayOrder;
import com.terranova.model.GatewayOrderPurpose;
import com.terranova.model.GatewayOrderStatus;
import com.terranova.model.NotificationType;
import com.terranova.model.Payment;
import com.terranova.model.PaymentMethod;
import com.terranova.model.PaymentStatus;
import com.terranova.model.User;
import com.terranova.model.WalletTransaction;
import com.terranova.repository.BookingRepository;
import com.terranova.repository.GatewayOrderRepository;
import com.terranova.repository.PaymentRepository;
import com.terranova.repository.UserRepository;
import com.terranova.security.AuthUser;
import com.terranova.service.payment.ChargeRequest;
import com.terranova.service.payment.CheckoutGateway;
import com.terranova.service.payment.CheckoutGateway.CheckoutOrder;
import com.terranova.service.payment.DirectChargeGateway;
import com.terranova.service.payment.GatewayResult;
import com.terranova.service.payment.TransactionRefGenerator;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * All money coming in: booking payments (mock, wallet, Razorpay checkout) and wallet top-ups (mock, Razorpay).
 * Providers are reached only through {@link DirectChargeGateway} / {@link CheckoutGateway}.
 */
@Service
public class PaymentService {

    private static final String MERCHANT_NAME = "Terranova";
    private static final DateTimeFormatter SLOT_FMT = DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm", Locale.ENGLISH);

    private final PaymentRepository paymentRepository;
    private final BookingRepository bookingRepository;
    private final GatewayOrderRepository orderRepository;
    private final UserRepository userRepository;
    private final BookingService bookingService;
    private final WalletService walletService;
    private final NotificationService notificationService;
    private final DirectChargeGateway mockGateway;
    private final CheckoutGateway checkoutGateway;
    private final TransactionRefGenerator refGenerator;
    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    public PaymentService(PaymentRepository paymentRepository, BookingRepository bookingRepository,
                          GatewayOrderRepository orderRepository, UserRepository userRepository,
                          BookingService bookingService, WalletService walletService,
                          NotificationService notificationService, DirectChargeGateway mockGateway,
                          CheckoutGateway checkoutGateway, TransactionRefGenerator refGenerator,
                          MongoTemplate mongoTemplate, Clock clock) {
        this.paymentRepository = paymentRepository;
        this.bookingRepository = bookingRepository;
        this.orderRepository = orderRepository;
        this.userRepository = userRepository;
        this.bookingService = bookingService;
        this.walletService = walletService;
        this.notificationService = notificationService;
        this.mockGateway = mockGateway;
        this.checkoutGateway = checkoutGateway;
        this.refGenerator = refGenerator;
        this.mongoTemplate = mongoTemplate;
        this.clock = clock;
    }

    public PaymentConfigResponse config() {
        return new PaymentConfigResponse(checkoutGateway.isEnabled(), checkoutGateway.keyId(), true, true);
    }

    // ------------------------------------------------------------------ mock

    /**
     * Mock payment (UPI / CARD; WALLET accepted for backwards compatibility and treated as a mock charge).
     * Simulated failure: payment FAILED, booking stays PENDING_PAYMENT with paymentStatus FAILED (retry allowed).
     */
    public PaymentResponse pay(AuthUser user, MockPaymentRequest req) {
        if (req.method() == PaymentMethod.RAZORPAY) {
            throw new BadRequestException("Use /payments/razorpay/order and /payments/razorpay/verify for Razorpay");
        }
        Booking booking = payableBooking(user, req.bookingId());
        GatewayResult result = mockGateway.charge(new ChargeRequest(
                booking.getId(), booking.getUserId(), booking.getAmount(), req.method(), req.shouldFail()));
        if (result.success()) {
            return succeed(booking, req.method(), result.transactionRef(), null, null);
        }
        return fail(booking, req.method(), result.transactionRef(), null, null, result.message());
    }

    // ------------------------------------------------------------------ wallet

    public PaymentResponse payWithWallet(AuthUser user, String bookingId) {
        Booking booking = payableBooking(user, bookingId);
        String ref = refGenerator.next();
        walletService.debit(booking.getUserId(), booking.getAmount(),
                "Booking: " + booking.getStationName() + " (" + booking.getStartTime().format(SLOT_FMT) + ")",
                booking.getId());
        return succeed(booking, PaymentMethod.WALLET, ref, null, null);
    }

    // ------------------------------------------------------------------ Razorpay booking payment

    public RazorpayOrderResponse createRazorpayOrder(AuthUser user, String bookingId) {
        requireRazorpay();
        Booking booking = payableBooking(user, bookingId);
        long paise = Math.round(booking.getAmount() * 100);
        CheckoutOrder order = checkoutGateway.createOrder(paise, "booking_" + booking.getId(),
                Map.of("bookingId", booking.getId(), "userId", booking.getUserId()));
        saveOrder(order, booking.getUserId(), GatewayOrderPurpose.BOOKING, booking.getId());
        String description = "Charging slot at " + booking.getStationName() + " - "
                + booking.getStartTime().format(SLOT_FMT);
        return orderResponse(order, booking.getId(), description, booking.getUserId());
    }

    /** Verifies the checkout signature. Invalid: a FAILED payment is recorded and 400 returned. */
    public PaymentResponse verifyRazorpayPayment(AuthUser user, RazorpayVerifyRequest req) {
        requireRazorpay();
        Booking booking = payableBooking(user, req.bookingId());
        GatewayOrder order = ownOrder(user, req.razorpayOrderId(), GatewayOrderPurpose.BOOKING);
        if (!booking.getId().equals(order.getBookingId())) {
            throw new BadRequestException("Razorpay order does not belong to this booking");
        }
        String ref = refGenerator.next();
        if (!checkoutGateway.verifySignature(req.razorpayOrderId(), req.razorpayPaymentId(), req.razorpaySignature())) {
            order.setStatus(GatewayOrderStatus.FAILED);
            orderRepository.save(order);
            fail(booking, PaymentMethod.RAZORPAY, ref, req.razorpayOrderId(), req.razorpayPaymentId(),
                    "signature verification failed");
            throw new BadRequestException("Payment verification failed: invalid Razorpay signature");
        }
        order.setStatus(GatewayOrderStatus.PAID);
        orderRepository.save(order);
        return succeed(booking, PaymentMethod.RAZORPAY, ref, req.razorpayOrderId(), req.razorpayPaymentId());
    }

    // ------------------------------------------------------------------ wallet top-ups

    public WalletTopupResponse mockTopup(String userId, double amount) {
        WalletTransaction t = walletService.credit(userId, amount, "Wallet top-up (mock)", refGenerator.next());
        return topupDone(userId, t);
    }

    public RazorpayOrderResponse createTopupOrder(String userId, double amount) {
        requireRazorpay();
        long paise = Math.round(amount * 100);
        CheckoutOrder order = checkoutGateway.createOrder(paise, "topup_" + userId + "_" + System.currentTimeMillis(),
                Map.of("purpose", "wallet_topup", "userId", userId));
        saveOrder(order, userId, GatewayOrderPurpose.TOPUP, null);
        return orderResponse(order, null, "Terranova wallet top-up", userId);
    }

    public WalletTopupResponse verifyTopup(AuthUser user, TopupVerifyRequest req) {
        requireRazorpay();
        GatewayOrder order = ownOrder(user, req.razorpayOrderId(), GatewayOrderPurpose.TOPUP);
        if (order.getStatus() == GatewayOrderStatus.PAID) {
            throw new BadRequestException("This top-up has already been credited");
        }
        if (!checkoutGateway.verifySignature(req.razorpayOrderId(), req.razorpayPaymentId(), req.razorpaySignature())) {
            order.setStatus(GatewayOrderStatus.FAILED);
            orderRepository.save(order);
            throw new BadRequestException("Payment verification failed: invalid Razorpay signature");
        }
        order.setStatus(GatewayOrderStatus.PAID);
        orderRepository.save(order);
        WalletTransaction t = walletService.credit(user.id(), order.amountRupees(), "Wallet top-up (Razorpay)",
                req.razorpayPaymentId());
        return topupDone(user.id(), t);
    }

    private WalletTopupResponse topupDone(String userId, WalletTransaction t) {
        notificationService.notify(userId, NotificationType.WALLET, "Wallet topped up",
                String.format(Locale.ROOT, "Rs. %.2f added to your wallet. New balance: Rs. %.2f.",
                        t.getAmount(), t.getBalanceAfter()), null);
        return new WalletTopupResponse(t.getBalanceAfter(), WalletTransactionResponse.from(t));
    }

    // ------------------------------------------------------------------ queries

    public List<PaymentResponse> myPayments(String userId) {
        return paymentRepository.findByUserIdOrderByPaymentDateDesc(userId).stream()
                .map(PaymentResponse::from).toList();
    }

    public PageResponse<PaymentResponse> adminSearch(PaymentStatus status, int page, int size) {
        Criteria where = status == null ? new Criteria() : Criteria.where("status").is(status);
        long total = mongoTemplate.count(new Query(where), Payment.class);
        List<Payment> items = mongoTemplate.find(new Query(where)
                .with(PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "paymentDate"))), Payment.class);
        return PageResponse.of(items, PaymentResponse::from, page, size, total);
    }

    // ------------------------------------------------------------------ helpers

    /** Booking owned by the caller, awaiting payment and not expired. */
    private Booking payableBooking(AuthUser user, String bookingId) {
        Booking booking = bookingService.getOwned(user, bookingId);
        if (booking.getStatus() != BookingStatus.PENDING_PAYMENT) {
            throw new BadRequestException("Booking is not awaiting payment (status " + booking.getStatus() + ")");
        }
        if (booking.isPendingExpired(LocalDateTime.now(clock), BookingService.PENDING_EXPIRY_MINUTES)) {
            booking.setStatus(BookingStatus.CANCELLED);
            bookingRepository.save(booking);
            throw new BadRequestException("Booking expired: payment must be completed within "
                    + BookingService.PENDING_EXPIRY_MINUTES + " minutes of booking");
        }
        return booking;
    }

    private PaymentResponse succeed(Booking booking, PaymentMethod method, String ref, String orderId, String paymentId) {
        Payment saved = paymentRepository.save(payment(booking, method, ref, PaymentStatus.SUCCESS, orderId, paymentId));
        booking.setStatus(BookingStatus.CONFIRMED);
        booking.setPaymentStatus(PaymentStatus.SUCCESS);
        booking.setPaymentMethod(method);
        bookingRepository.save(booking);
        notificationService.notify(booking.getUserId(), NotificationType.PAYMENT_SUCCESS, "Payment successful",
                String.format(Locale.ROOT, "Rs. %.2f paid via %s (ref %s). Your slot at %s on %s is confirmed. "
                                + "Check-in code: %s.", booking.getAmount(), method, ref, booking.getStationName(),
                        booking.getStartTime().format(SLOT_FMT), booking.getCheckInCode()), booking.getId());
        return PaymentResponse.from(saved);
    }

    private PaymentResponse fail(Booking booking, PaymentMethod method, String ref, String orderId, String paymentId,
                                 String reason) {
        Payment saved = paymentRepository.save(payment(booking, method, ref, PaymentStatus.FAILED, orderId, paymentId));
        booking.setPaymentStatus(PaymentStatus.FAILED);
        bookingRepository.save(booking);
        notificationService.notify(booking.getUserId(), NotificationType.PAYMENT_FAILED, "Payment failed",
                "Payment for your booking at " + booking.getStationName() + " failed (" + reason
                        + "). You can retry within " + BookingService.PENDING_EXPIRY_MINUTES
                        + " minutes of booking.", booking.getId());
        return PaymentResponse.from(saved);
    }

    private Payment payment(Booking booking, PaymentMethod method, String ref, PaymentStatus status,
                            String orderId, String paymentId) {
        LocalDateTime now = LocalDateTime.now(clock);
        Payment p = new Payment();
        p.setBookingId(booking.getId());
        p.setUserId(booking.getUserId());
        p.setUserName(booking.getUserName());
        p.setStationId(booking.getStationId());
        p.setStationName(booking.getStationName());
        p.setAmount(booking.getAmount());
        p.setMethod(method);
        p.setTransactionRef(ref);
        p.setStatus(status);
        p.setGatewayOrderId(orderId);
        p.setGatewayPaymentId(paymentId);
        p.setPaymentDate(now);
        p.setCreatedAt(now);
        return p;
    }

    private void requireRazorpay() {
        if (!checkoutGateway.isEnabled()) {
            throw new ServiceUnavailableException(
                    "Razorpay is not configured on this server. Use wallet or mock payment instead.");
        }
    }

    private void saveOrder(CheckoutOrder order, String userId, GatewayOrderPurpose purpose, String bookingId) {
        GatewayOrder o = new GatewayOrder();
        o.setOrderId(order.orderId());
        o.setUserId(userId);
        o.setPurpose(purpose);
        o.setBookingId(bookingId);
        o.setAmountPaise(order.amountPaise());
        o.setStatus(GatewayOrderStatus.CREATED);
        o.setCreatedAt(LocalDateTime.now(clock));
        orderRepository.save(o);
    }

    private GatewayOrder ownOrder(AuthUser user, String orderId, GatewayOrderPurpose purpose) {
        GatewayOrder order = orderRepository.findByOrderId(orderId)
                .orElseThrow(() -> new NotFoundException("Unknown Razorpay order " + orderId));
        if (!order.getUserId().equals(user.id())) {
            throw new ForbiddenException("This Razorpay order belongs to another user");
        }
        if (order.getPurpose() != purpose) {
            throw new BadRequestException("Razorpay order is not a " + purpose.name().toLowerCase(Locale.ROOT) + " order");
        }
        return order;
    }

    private RazorpayOrderResponse orderResponse(CheckoutOrder order, String bookingId, String description, String userId) {
        User u = userRepository.findById(userId).orElse(null);
        Prefill prefill = u == null ? new Prefill(null, null, null) : new Prefill(u.getName(), u.getEmail(), u.getPhone());
        return new RazorpayOrderResponse(order.orderId(), order.amountPaise(), order.currency(),
                checkoutGateway.keyId(), bookingId, MERCHANT_NAME, description, prefill);
    }
}
