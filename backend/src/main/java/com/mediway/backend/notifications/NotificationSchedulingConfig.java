package com.mediway.backend.notifications;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "app.notifications.dispatcher-enabled", havingValue = "true")
public class NotificationSchedulingConfig {
}
