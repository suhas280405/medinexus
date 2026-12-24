package com.mediway.backend.identity;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Opt-in initial admin provisioning. There is no public administrator registration. */
@Component
@ConditionalOnProperty(name = "app.bootstrap-admin.enabled", havingValue = "true")
public class AdminBootstrap implements CommandLineRunner {
    private final AccountRepository accounts;
    private final AccountService service;

    @Value("${BOOTSTRAP_ADMIN_EMAIL}")
    private String email;

    @Value("${BOOTSTRAP_ADMIN_PASSWORD}")
    private String password;

    public AdminBootstrap(AccountRepository accounts, AccountService service) {
        this.accounts = accounts;
        this.service = service;
    }

    @Override
    public void run(String... args) {
        if (accounts.count() != 0) {
            throw new IllegalStateException("Admin bootstrap requires an empty accounts table; disable bootstrap after first start");
        }
        service.provision("Administrator", email, password, Account.Role.ADMIN, null);
    }
}
