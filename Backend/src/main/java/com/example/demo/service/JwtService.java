
package com.example.demo.service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Date;

@Service
public class JwtService {

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);

    /**
     * Signing key for login tokens. Read from configuration, never stored in Git:
     *   environment variable JWT_SECRET   (or property jwt.secret)
     * It must be at least 32 characters. If it is not set, a random key is made at
     * startup: everything still works, but users must log in again after every
     * backend restart, and tokens from one laptop won't work on another.
     */
    private final SecretKey secretKey;

    public JwtService(@Value("${jwt.secret:}") String configuredSecret) {
        if (configuredSecret == null || configuredSecret.isBlank()) {
            byte[] random = new byte[32];
            new SecureRandom().nextBytes(random);
            this.secretKey = Keys.hmacShaKeyFor(random);
            log.warn("JWT_SECRET is not set: using a random signing key for this run. "
                    + "Users will need to log in again after a restart.");
        } else {
            byte[] bytes = configuredSecret.getBytes(StandardCharsets.UTF_8);
            if (bytes.length < 32) {
                throw new IllegalStateException(
                        "JWT_SECRET must be at least 32 characters long (it has " + bytes.length + ").");
            }
            this.secretKey = Keys.hmacShaKeyFor(bytes);
        }
    }

    private final long expirationTime = 1000 * 60 * 60;

    public String generateToken(String email, String role) {
        return generateToken(email, role, null);
    }

    /** name is the user's display name, shown in the top bar (not used for security). */
    public String generateToken(String email, String role, String name) {

        Date now = new Date();
        Date expiry = new Date(now.getTime() + expirationTime);

        return Jwts.builder()
                .subject(email)
                .claim("role", role)
                .claim("name", name == null || name.isBlank() ? null : name.trim())
                .issuedAt(now)
                .expiration(expiry)
                .signWith(secretKey)
                .compact();
    }

    public Claims extractClaims(String token) {

        return Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public String extractEmail(String token) {
        return extractClaims(token).getSubject();
    }

    public String extractRole(String token) {
        return extractClaims(token).get("role", String.class);
    }
}
