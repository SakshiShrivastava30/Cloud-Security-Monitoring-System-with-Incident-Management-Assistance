
package com.example.demo.service;

import com.example.demo.entity.User;
import com.example.demo.repository.UserRepository;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.regex.Pattern;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final SettingsService settingsService;
    private final NotificationService notificationService;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            SettingsService settingsService,
            NotificationService notificationService) {

        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.settingsService = settingsService;
        this.notificationService = notificationService;
    }

    public boolean selfRegistrationAllowed() {
        return settingsService.selfRegistrationAllowed();
    }

    private void validatePassword(String password) {

        if (password == null || password.length() < 8) {
            throw new IllegalArgumentException(
                    "Password must contain at least 8 characters");
        }

        if (!Pattern.compile("[A-Z]").matcher(password).find()) {
            throw new IllegalArgumentException(
                    "Password must contain an uppercase letter");
        }

        if (!Pattern.compile("[a-z]").matcher(password).find()) {
            throw new IllegalArgumentException(
                    "Password must contain a lowercase letter");
        }

        if (!Pattern.compile("[0-9]").matcher(password).find()) {
            throw new IllegalArgumentException(
                    "Password must contain a number");
        }

        if (!Pattern.compile("[^A-Za-z0-9\\s]").matcher(password).find()) {
            throw new IllegalArgumentException(
                    "Password must contain a special character");
        }
    }

    private String normalizeEmail(String email) {

        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Email is required");
        }

        return email.trim().toLowerCase(Locale.ROOT);
    }

    @Transactional
    public User register(String name, String email, String password) {

        if (!settingsService.selfRegistrationAllowed()) {
            throw new IllegalStateException(
                    "New accounts are disabled. Ask an Admin to create one for you.");
        }

        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Name is required");
        }

        validatePassword(password);

        String normalizedEmail = normalizeEmail(email);

        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new IllegalArgumentException(
                    "Email already registered");
        }

        User user = new User();

        user.setName(name.trim());
        user.setEmail(normalizedEmail);
        user.setPassword(passwordEncoder.encode(password));
        user.setRole("VIEWER");

        User saved = userRepository.save(user);

        notificationService.notifyRole("ADMIN", NotificationService.SYSTEM, "INFO",
                "New user registered: " + saved.getName(),
                saved.getEmail() + " signed up and has the Viewer role. Change the role in User & Team Management if needed.",
                "User & Team Management", saved.getId());

        return saved;
    }

    /** Signed-in user changes their own password; the current one must match. */
    @Transactional
    public void changePassword(String email, String currentPassword, String newPassword) {

        User user = userRepository.findByEmail(normalizeEmail(email))
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

        if (currentPassword == null || user.getPassword() == null
                || !passwordEncoder.matches(currentPassword, user.getPassword())) {
            throw new IllegalArgumentException("Current password is incorrect");
        }
        if (passwordEncoder.matches(newPassword == null ? "" : newPassword, user.getPassword())) {
            throw new IllegalArgumentException("New password must be different from the current one");
        }

        validatePassword(newPassword);

        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
    }

    /** Fresh sign-in token, e.g. after the user renamed themselves. */
    @Transactional(readOnly = true)
    public String tokenFor(User user) {
        return jwtService.generateToken(
                user.getEmail(),
                user.getRole().trim().toUpperCase(Locale.ROOT),
                user.getName());
    }

    @Transactional(readOnly = true)
    public String login(String email, String password) {

        String normalizedEmail = normalizeEmail(email);

        if (password == null || password.isBlank()) {
            throw new IllegalArgumentException("Password is required");
        }

        User user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Invalid email or password"));

        if (user.getPassword() == null ||
                !passwordEncoder.matches(password, user.getPassword())) {

            throw new IllegalArgumentException(
                    "Invalid email or password");
        }

        if (Boolean.FALSE.equals(user.getActive())) {
            throw new IllegalArgumentException(
                    "This account has been deactivated. Contact an administrator.");
        }

        String role = user.getRole();

        if (role == null || role.isBlank()) {
            throw new IllegalArgumentException(
                    "User role is not configured");
        }

        return jwtService.generateToken(
                user.getEmail(),
                role.trim().toUpperCase(Locale.ROOT),
                user.getName()
        );
    }
}
