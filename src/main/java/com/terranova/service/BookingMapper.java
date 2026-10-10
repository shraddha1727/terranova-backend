package com.terranova.service;

import com.terranova.dto.response.BookingResponse;
import com.terranova.model.Booking;
import org.springframework.stereotype.Component;

/** Converts bookings to API responses, computing the live charging-session view. */
@Component
public class BookingMapper {

    private final ChargingSessionCalculator calculator;

    public BookingMapper(ChargingSessionCalculator calculator) {
        this.calculator = calculator;
    }

    public BookingResponse toResponse(Booking booking) {
        return BookingResponse.from(booking, calculator.view(booking.getSession()));
    }
}
