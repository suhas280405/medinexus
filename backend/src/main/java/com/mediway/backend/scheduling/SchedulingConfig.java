package com.mediway.backend.scheduling;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SchedulingConfig {
    @Bean
    public Clock clinicClock(@Value("${app.scheduling.clinic-timezone:UTC}") String clinicTimezone) {
        return Clock.system(ZoneId.of(clinicTimezone));
    }
}
