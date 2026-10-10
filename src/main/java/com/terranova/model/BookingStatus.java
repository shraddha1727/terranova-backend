package com.terranova.model;

/** Lifecycle of a booking: PENDING_PAYMENT -> CONFIRMED -> CHECKED_IN -> CHARGING -> COMPLETED, or CANCELLED. */
public enum BookingStatus {
    PENDING_PAYMENT, CONFIRMED, CHECKED_IN, CHARGING, COMPLETED, CANCELLED
}
