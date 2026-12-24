package com.mediway.backend;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;

/** Runs before JPA initialization so a mistyped test URL cannot recreate development tables. */
public class DisposableMySqlGuard implements ApplicationContextInitializer<ConfigurableApplicationContext> {
    @Override public void initialize(ConfigurableApplicationContext context) {
        String url=context.getEnvironment().getRequiredProperty("spring.datasource.url");
        if (!url.matches("jdbc:mysql://(127[.]0[.]0[.]1|localhost):[0-9]+/(mediway_auth_test|mediway_test)([?].*)?"))
            throw new IllegalStateException("MySQL tests require a dedicated localhost mediway_auth_test or mediway_test schema");
    }
}
