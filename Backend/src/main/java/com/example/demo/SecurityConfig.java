
package com.example.demo;

import com.example.demo.filter.JwtAuthenticationFilter;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import jakarta.servlet.DispatcherType;

import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;

import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http)
            throws Exception {

        http
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .csrf(csrf -> csrf.disable())
            .formLogin(form -> form.disable())
            .httpBasic(basic -> basic.disable())
            .logout(logout -> logout.disable())

            .sessionManagement(session -> session
                .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
            )

            .exceptionHandling(exception -> exception
                .authenticationEntryPoint(
                    new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)
                )
            )

            .authorizeHttpRequests(auth -> auth

                // Internal re-dispatches of an already-authorized request
                // (needed for the live SSE stream to finish cleanly)
                .dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()

                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()

                // Dashboard files, when the backend also serves the frontend (deployed build).
                // They hold no data: everything shown still comes from the protected APIs.
                .requestMatchers(HttpMethod.GET,
                    "/", "/index.html", "/favicon.svg", "/assets/**").permitAll()

                // Authentication APIs
                .requestMatchers("/api/auth/**").permitAll()

                // Honeypot APIs: Allow suspicious access attempts
                .requestMatchers("/api/honeypot/**").permitAll()

                // Python Agent: API key validated in Controller
                .requestMatchers(
                    HttpMethod.POST,
                    "/api/monitor/events/batch",
                    "/api/monitor/assets/report"
                ).permitAll()
                .requestMatchers(HttpMethod.GET, "/api/monitor/assets/pending-scan").permitAll()

                // Monitoring Dashboard: JWT required
                .requestMatchers(
                    HttpMethod.GET,
                    "/api/monitor/events/**"
                ).hasAnyRole("ADMIN", "ANALYST", "VIEWER")

                // User & Team Management: Admin only
                .requestMatchers("/api/management/**")
                    .hasRole("ADMIN")

                // All remaining APIs require authentication
                .anyRequest().authenticated()
            )

            .addFilterBefore(
                jwtAuthenticationFilter,
                UsernamePasswordAuthenticationFilter.class
            );

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {

        CorsConfiguration configuration = new CorsConfiguration();

        configuration.setAllowedOrigins(
            List.of("http://localhost:5173")
        );

        configuration.setAllowedMethods(
            List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
        );

        configuration.setAllowedHeaders(
            List.of("Authorization", "Content-Type", "X-Agent-Key")
        );

        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source =
            new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration("/**", configuration);

        return source;
    }
}
