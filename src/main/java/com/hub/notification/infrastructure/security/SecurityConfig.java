package com.hub.notification.infrastructure.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hub.notification.domain.ApiKeyRepository;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.net.URI;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final ObjectMapper objectMapper;

    public SecurityConfig(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        // NFR-10: BCrypt con factor de costo seguro de 10
        return new BCryptPasswordEncoder(10);
    }

    @Bean
    public ApiKeyAuthenticationFilter apiKeyAuthenticationFilter(
            ApiKeyRepository apiKeyRepository, PasswordEncoder passwordEncoder) {
        return new ApiKeyAuthenticationFilter(apiKeyRepository, passwordEncoder);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http, ApiKeyAuthenticationFilter apiKeyFilter) throws Exception {

        http
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                // Actuator observability endpoints (NFR-12) are open for scraping
                .requestMatchers("/actuator/**").permitAll()
                // Test webhook endpoint - only active in 'dev'/'test' profiles (see TestWebhookController @Profile)
                // Intentionally public to facilitate integration testing without API Key overhead.
                // SPRING_PROFILES_ACTIVE=dev activates it in Docker (docker-compose.yml).
                .requestMatchers("/api/v1/webhook/**").permitAll()
                // API key creation restricted strictly to ADMIN (RF-03)
                .requestMatchers("/api/v1/apikeys").hasRole("ADMIN")
                // Notification ingestion and status retrieval require ADMIN or NOTIFICATION role
                .requestMatchers("/api/v1/notifications/**").hasAnyRole("ADMIN", "NOTIFICATION")
                // Catch-all
                .anyRequest().authenticated()
            )
            .exceptionHandling(exceptions -> exceptions
                .authenticationEntryPoint(problemDetailAuthenticationEntryPoint())
                .accessDeniedHandler(problemDetailAccessDeniedHandler())
            )
            .addFilterBefore(apiKeyFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    /**
     * Custom AuthenticationEntryPoint to write RFC 7807 compliant 401 response
     */
    @Bean
    public AuthenticationEntryPoint problemDetailAuthenticationEntryPoint() {
        return (request, response, authException) -> {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);

            ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.UNAUTHORIZED,
                "Acceso denegado. Se requiere una API Key activa y valida para acceder a este recurso."
            );
            problemDetail.setType(URI.create("about:blank"));
            problemDetail.setTitle("No autorizado");
            problemDetail.setInstance(URI.create(request.getRequestURI()));

            response.getWriter().write(objectMapper.writeValueAsString(problemDetail));
        };
    }

    /**
     * Custom AccessDeniedHandler to write RFC 7807 compliant 403 response
     */
    @Bean
    public AccessDeniedHandler problemDetailAccessDeniedHandler() {
        return (request, response, accessDeniedException) -> {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);

            ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.FORBIDDEN,
                "Privilegios insuficientes. Tu API Key no tiene permisos para realizar esta accion."
            );
            problemDetail.setType(URI.create("about:blank"));
            problemDetail.setTitle("Prohibido");
            problemDetail.setInstance(URI.create(request.getRequestURI()));

            response.getWriter().write(objectMapper.writeValueAsString(problemDetail));
        };
    }
}
