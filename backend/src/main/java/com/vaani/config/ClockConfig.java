package com.vaani.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ClockConfig {

    public static final ZoneId ZONE_KOLKATA = ZoneId.of("Asia/Kolkata");

    @Bean
    public MutableClock clock() {
        return new MutableClock(ZONE_KOLKATA);
    }
}
