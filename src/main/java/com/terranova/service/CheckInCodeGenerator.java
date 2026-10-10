package com.terranova.service;

import com.terranova.repository.BookingRepository;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;

/** Generates unique 8-character uppercase alphanumeric check-in codes (no ambiguous 0/O/1/I). */
@Component
public class CheckInCodeGenerator {

    static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    static final int LENGTH = 8;

    private final SecureRandom random = new SecureRandom();
    private final BookingRepository bookingRepository;

    public CheckInCodeGenerator(BookingRepository bookingRepository) {
        this.bookingRepository = bookingRepository;
    }

    public String next() {
        for (int attempt = 0; attempt < 20; attempt++) {
            String code = random();
            if (!bookingRepository.existsByCheckInCode(code)) {
                return code;
            }
        }
        throw new IllegalStateException("Could not generate a unique check-in code");
    }

    public String random() {
        StringBuilder sb = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }
}
