
package com.example.demo.controller;

import com.example.demo.entity.User;
import com.example.demo.service.AuthService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    // REGISTER
    @PostMapping("/register")
    public ResponseEntity<String> register(
            @RequestParam String name,
            @RequestParam String email,
            @RequestParam String password) {

        try {
            User user = authService.register(
                    name.trim(),
                    email.trim(),
                    password
            );

            return ResponseEntity.status(HttpStatus.CREATED)
                    .body("User registered successfully. User ID: " + user.getId());

        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (IllegalStateException e) {
            // Self-registration switched off in Settings & Configuration
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Registration failed: " + e.getMessage());
        }
    }

    // Lets the sign-in page hide "Create account" when an Admin turned it off.
    @GetMapping("/registration-status")
    public java.util.Map<String, Boolean> registrationStatus() {
        return java.util.Map.of("allowed", authService.selfRegistrationAllowed());
    }

    // LOGIN
    @PostMapping("/login")
    public ResponseEntity<String> login(
            @RequestParam String email,
            @RequestParam String password) {

        try {
            String token = authService.login(
                    email.trim(),
                    password
            );

            return ResponseEntity.ok(token);

        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Login failed: " + e.getMessage());
        }
    }
}
