package com.terranova.service;

import com.terranova.dto.response.GatewayResponses.NotificationResponse;
import com.terranova.exception.ForbiddenException;
import com.terranova.exception.NotFoundException;
import com.terranova.model.Notification;
import com.terranova.model.NotificationType;
import com.terranova.repository.NotificationRepository;
import com.terranova.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Stores in-app notifications and (optionally) e-mails the important ones. */
@Service
public class NotificationService {

    /** Types that are also sent by e-mail when mail is configured. */
    static final Set<NotificationType> EMAIL_TYPES = EnumSet.of(
            NotificationType.PAYMENT_SUCCESS, NotificationType.REMINDER, NotificationType.BOOKING_CANCELLED,
            NotificationType.REFUND, NotificationType.COMPLAINT_UPDATE);

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final EmailService emailService;
    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    public NotificationService(NotificationRepository notificationRepository, UserRepository userRepository,
                               EmailService emailService, MongoTemplate mongoTemplate, Clock clock) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
        this.emailService = emailService;
        this.mongoTemplate = mongoTemplate;
        this.clock = clock;
    }

    /** Creates a notification. Never throws: a notification problem must not break the business action. */
    public Notification notify(String userId, NotificationType type, String title, String message, String bookingId) {
        try {
            Notification n = new Notification();
            n.setUserId(userId);
            n.setType(type);
            n.setTitle(title);
            n.setMessage(message);
            n.setBookingId(bookingId);
            n.setRead(false);
            n.setCreatedAt(LocalDateTime.now(clock));
            Notification saved = notificationRepository.save(n);
            if (EMAIL_TYPES.contains(type)) {
                userRepository.findById(userId).ifPresent(u -> emailService.send(u.getEmail(), title, message));
            }
            return saved;
        } catch (RuntimeException e) {
            log.warn("Could not create {} notification for user {}: {}", type, userId, e.getMessage());
            return null;
        }
    }

    public List<NotificationResponse> list(String userId) {
        return notificationRepository.findTop50ByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(NotificationResponse::from).toList();
    }

    public long unreadCount(String userId) {
        return notificationRepository.countByUserIdAndReadFalse(userId);
    }

    public NotificationResponse markRead(String userId, String id) {
        Notification n = notificationRepository.findById(id).orElseThrow(() -> NotFoundException.of("Notification", id));
        if (!n.getUserId().equals(userId)) {
            throw new ForbiddenException("You do not have access to this notification");
        }
        if (!n.isRead()) {
            n.setRead(true);
            n = notificationRepository.save(n);
        }
        return NotificationResponse.from(n);
    }

    public void markAllRead(String userId) {
        mongoTemplate.updateMulti(new Query(Criteria.where("userId").is(userId).and("read").is(false)),
                new Update().set("read", true), Notification.class);
    }
}
