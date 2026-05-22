package com.hub.notification.infrastructure.security;

import com.hub.notification.domain.ApiKey;
import com.hub.notification.domain.ApiKeyRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;

public class ApiKeyAuthenticationFilter extends OncePerRequestFilter {

    private static final String HEADER_NAME = "X-API-KEY";
    private final ApiKeyRepository apiKeyRepository;
    private final PasswordEncoder passwordEncoder;

    public ApiKeyAuthenticationFilter(ApiKeyRepository apiKeyRepository, PasswordEncoder passwordEncoder) {
        this.apiKeyRepository = apiKeyRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        String rawKey = request.getHeader(HEADER_NAME);

        if (rawKey != null && !rawKey.trim().isEmpty()) {
            LocalDateTime now = LocalDateTime.now();
            List<ApiKey> activeKeys = apiKeyRepository.findActiveKeys(now);

            ApiKey matchedKey = null;
            for (ApiKey activeKey : activeKeys) {
                if (passwordEncoder.matches(rawKey, activeKey.getEncryptedKey())) {
                    matchedKey = activeKey;
                    break;
                }
            }

            if (matchedKey != null) {
                SimpleGrantedAuthority authority = new SimpleGrantedAuthority("ROLE_" + matchedKey.getRole().name());
                ApiKeyAuthenticationToken authentication = new ApiKeyAuthenticationToken(
                        rawKey,
                        List.of(authority)
                );
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        }

        filterChain.doFilter(request, response);
    }
}
