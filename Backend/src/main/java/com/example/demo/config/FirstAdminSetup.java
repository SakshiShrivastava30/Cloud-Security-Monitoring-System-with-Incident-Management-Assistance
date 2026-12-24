package com.example.demo.config;

import com.example.demo.entity.User;
import com.example.demo.repository.UserRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * Creates the first Admin on a new server from ADMIN_EMAIL and ADMIN_PASSWORD.
 * Does nothing when they are not set, or when any Admin already exists, so it
 * never changes an existing account.
 */
@Component
public class FirstAdminSetup implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(FirstAdminSetup.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final String email;
    private final String password;

    public FirstAdminSetup(UserRepository userRepository,
                           PasswordEncoder passwordEncoder,
                           @Value("${admin.email:}") String email,
                           @Value("${admin.password:}") String password) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.email = email.trim().toLowerCase(Locale.ROOT);
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email.isEmpty() || password.isEmpty()) {
            return;
        }
        boolean adminExists = userRepository.findAll().stream()
                .anyMatch(u -> "ADMIN".equalsIgnoreCase(u.getRole()));
        if (adminExists) {
            return;
        }
        if (userRepository.existsByEmail(email)) {
            log.warn("ADMIN_EMAIL already belongs to a non-Admin account. No Admin was created.");
            return;
        }
        if (password.length() < 12) {
            log.error("ADMIN_PASSWORD must be at least 12 characters. No Admin was created.");
            return;
        }

        User admin = new User();
        admin.setName("Administrator");
        admin.setEmail(email);
        admin.setPassword(passwordEncoder.encode(password));
        admin.setRole("ADMIN");
        userRepository.save(admin);
        log.info("Created the first Admin account from ADMIN_EMAIL.");
    }
}
