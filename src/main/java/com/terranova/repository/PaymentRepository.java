package com.terranova.repository;

import com.terranova.model.Payment;
import com.terranova.model.PaymentStatus;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends MongoRepository<Payment, String> {

    List<Payment> findByUserIdOrderByPaymentDateDesc(String userId);

    Optional<Payment> findFirstByBookingIdAndStatus(String bookingId, PaymentStatus status);

    Optional<Payment> findFirstByBookingIdAndStatusInOrderByPaymentDateDesc(
            String bookingId, java.util.Collection<PaymentStatus> statuses);
}
