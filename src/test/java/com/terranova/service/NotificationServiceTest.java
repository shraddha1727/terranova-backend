package com.terranova.service;

import com.terranova.exception.ForbiddenException;
import com.terranova.model.Notification;
import com.terranova.model.NotificationType;
import com.terranova.model.User;
import com.terranova.repository.NotificationRepository;
import com.terranova.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.time.Clock;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock NotificationRepository notificationRepository;
    @Mock UserRepository userRepository;
    @Mock EmailService emailService;
    @Mock MongoTemplate mongoTemplate;

    private NotificationService service;

    @BeforeEach
    void setUp() {
        service = new NotificationService(notificationRepository, userRepository, emailService, mongoTemplate,
                Clock.systemDefaultZone());
    }

    @Test
    void createsUnreadNotification() {
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));

        Notification n = service.notify("u1", NotificationType.BOOKING_CREATED, "Booking created", "msg", "b1");

        assertThat(n.getUserId()).isEqualTo("u1");
        assertThat(n.getType()).isEqualTo(NotificationType.BOOKING_CREATED);
        assertThat(n.getBookingId()).isEqualTo("b1");
        assertThat(n.isRead()).isFalse();
        assertThat(n.getCreatedAt()).isNotNull();
        verify(emailService, never()).send(anyString(), anyString(), anyString());
    }

    @Test
    void importantTypesAreAlsoEmailed() {
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));
        User u = new User();
        u.setEmail("user@terranova.com");
        when(userRepository.findById("u1")).thenReturn(Optional.of(u));

        service.notify("u1", NotificationType.PAYMENT_SUCCESS, "Payment successful", "paid", "b1");

        verify(emailService).send("user@terranova.com", "Payment successful", "paid");
    }

    @Test
    void emailTypesMatchContract() {
        assertThat(NotificationService.EMAIL_TYPES).containsExactlyInAnyOrder(
                NotificationType.PAYMENT_SUCCESS, NotificationType.REMINDER, NotificationType.BOOKING_CANCELLED,
                NotificationType.REFUND, NotificationType.COMPLAINT_UPDATE);
    }

    @Test
    void storageFailureDoesNotPropagate() {
        when(notificationRepository.save(any(Notification.class)))
                .thenThrow(new DataAccessResourceFailureException("down"));
        assertThat(service.notify("u1", NotificationType.WALLET, "t", "m", null)).isNull();
    }

    @Test
    void cannotMarkSomeoneElsesNotificationRead() {
        Notification n = new Notification();
        n.setUserId("other");
        when(notificationRepository.findById("n1")).thenReturn(Optional.of(n));
        assertThatThrownBy(() -> service.markRead("u1", "n1")).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void htmlTemplateEscapesContent() {
        assertThat(EmailService.html("Hi <b>", "a & b")).contains("Hi &lt;b&gt;").contains("a &amp; b");
    }
}
