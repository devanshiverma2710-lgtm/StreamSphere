package com.streamsphere.backend.auth.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Enforces defense-in-depth CSRF protection on authentication endpoints that set or consume cookies:
 * - Cookie-issuing endpoints (/api/v1/auth/login, /api/v1/auth/register):
 *   1. Rejects browser cross-site fetches (Sec-Fetch-Site: cross-site).
 *   2. Validates Origin (or Referer origin fallback) against configured allowed origins.
 * - Cookie-authenticated endpoints (/api/v1/auth/refresh, /api/v1/auth/logout):
 *   1. Enforces the same Sec-Fetch-Site and Origin/Referer checks.
 *   2. Validates the double-submit CSRF token between the ss_csrf cookie and X-CSRF-TOKEN header.
 */
public class CookieEndpointCsrfFilter extends OncePerRequestFilter {

    private static final List<String> ORIGIN_PROTECTED_ENDPOINTS = List.of(
            "/api/v1/auth/login",
            "/api/v1/auth/register",
            "/api/v1/auth/refresh",
            "/api/v1/auth/logout"
    );

    private static final List<String> DOUBLE_SUBMIT_CSRF_ENDPOINTS = List.of(
            "/api/v1/auth/refresh",
            "/api/v1/auth/logout"
    );

    private final CorsProperties corsProperties;
    private final RefreshTokenProperties refreshTokenProperties;
    private final RefreshCookieService refreshCookieService;

    public CookieEndpointCsrfFilter(
            CorsProperties corsProperties,
            RefreshTokenProperties refreshTokenProperties,
            RefreshCookieService refreshCookieService
    ) {
        this.corsProperties = corsProperties;
        this.refreshTokenProperties = refreshTokenProperties;
        this.refreshCookieService = refreshCookieService;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!HttpMethod.POST.matches(request.getMethod())) {
            return true;
        }
        String path = resolveApplicationPath(request);
        return !ORIGIN_PROTECTED_ENDPOINTS.contains(path);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String secFetchSite = request.getHeader("Sec-Fetch-Site");
        if (secFetchSite != null && "cross-site".equalsIgnoreCase(secFetchSite.trim())) {
            writeForbidden(response, "CSRF_VALIDATION_FAILED", "Cross-site requests are not permitted");
            return;
        }

        if (Boolean.TRUE.equals(refreshTokenProperties.requireOriginValidation())) {
            String requestOrigin = resolveOrigin(request);
            if (requestOrigin == null || !isAllowedOrigin(requestOrigin)) {
                writeForbidden(response, "INVALID_ORIGIN", "Invalid or missing request origin");
                return;
            }
        }

        String path = resolveApplicationPath(request);
        if (DOUBLE_SUBMIT_CSRF_ENDPOINTS.contains(path)) {
            RefreshCookieService.CookieLookupResult cookieResult = refreshCookieService.extractCsrfCookieResult(request);
            String cookieToken = switch (cookieResult) {
                case RefreshCookieService.CookieLookupResult.Present present -> present.value();
                case RefreshCookieService.CookieLookupResult.Ambiguous ignored -> {
                    writeForbidden(response, "CSRF_VALIDATION_FAILED", "Ambiguous duplicate CSRF cookies");
                    yield null;
                }
                case RefreshCookieService.CookieLookupResult.Missing ignored -> {
                    writeForbidden(response, "CSRF_VALIDATION_FAILED", "Invalid or missing CSRF token");
                    yield null;
                }
            };
            if (cookieToken == null) {
                return;
            }

            String headerToken = request.getHeader(refreshTokenProperties.csrfHeaderName());
            if (headerToken == null || headerToken.isBlank()
                    || !constantTimeEquals(cookieToken, headerToken)) {
                writeForbidden(response, "CSRF_VALIDATION_FAILED", "Invalid or missing CSRF token");
                return;
            }
        }

        filterChain.doFilter(request, response);
    }

    private String resolveApplicationPath(HttpServletRequest request) {
        String contextPath = request.getContextPath();
        String requestUri = request.getRequestURI();
        return (contextPath != null && !contextPath.isEmpty() && requestUri.startsWith(contextPath))
                ? requestUri.substring(contextPath.length())
                : requestUri;
    }

    private String resolveOrigin(HttpServletRequest request) {
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        if (origin != null && !origin.isBlank()) {
            return normalizeOrigin(origin);
        }

        String referer = request.getHeader(HttpHeaders.REFERER);
        if (referer == null || referer.isBlank()) {
            return null;
        }

        try {
            URI uri = URI.create(referer.trim());
            if (uri.getScheme() == null || uri.getAuthority() == null) {
                return null;
            }
            return normalizeOrigin(uri.getScheme() + "://" + uri.getAuthority());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private boolean isAllowedOrigin(String candidateOrigin) {
        for (String allowed : corsProperties.allowedOrigins()) {
            if (allowed != null && normalizeOrigin(allowed).equals(candidateOrigin)) {
                return true;
            }
        }
        return false;
    }

    private String normalizeOrigin(String origin) {
        String trimmed = origin.trim().toLowerCase(Locale.ROOT);
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8)
        );
    }

    private void writeForbidden(HttpServletResponse response, String code, String message) throws IOException {
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(
                """
                {"status":403,"code":"%s","message":"%s","timestamp":"%s"}
                """.formatted(code, message, Instant.now())
        );
    }
}
