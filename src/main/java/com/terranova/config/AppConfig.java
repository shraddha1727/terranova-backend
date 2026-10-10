package com.terranova.config;

import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateTimeDeserializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Application-wide beans: clock (injectable for tests), JSON date format, scheduling, async (e-mail). */
@Configuration
@EnableScheduling
@EnableAsync
public class AppConfig {

    /** Server-local time, as the contract specifies LocalDateTime without timezone. */
    @Bean
    public Clock clock() {
        return Clock.systemDefaultZone();
    }

    /**
     * Serialise LocalDateTime as "yyyy-MM-dd'T'HH:mm:ss" (no fractional seconds) as in the contract.
     * Deserialisation stays ISO-8601 lenient (accepts "2026-10-10T14:00" and "2026-10-10T14:00:00").
     */
    @Bean
    public Jackson2ObjectMapperBuilderCustomizer jsonDateCustomizer() {
        DateTimeFormatter out = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
        return builder -> builder
                .serializerByType(LocalDateTime.class, new LocalDateTimeSerializer(out))
                .deserializerByType(LocalDateTime.class, LocalDateTimeDeserializer.INSTANCE);
    }
}
