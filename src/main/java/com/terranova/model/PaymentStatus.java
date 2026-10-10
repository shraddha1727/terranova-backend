package com.terranova.model;

/** Payment state (PENDING is only used on bookings, never on Payment documents). */
public enum PaymentStatus {
    PENDING, SUCCESS, FAILED, REFUNDED
}
