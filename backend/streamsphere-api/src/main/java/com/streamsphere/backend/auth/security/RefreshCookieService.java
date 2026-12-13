package com.streamsphere.backend.auth.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;

public class RefreshCookieService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Base64.Encoder BASE64_URL_ENCODER = Base64.getUrlEncoder().withoutPadding();

    private final RefreshTokenProperties properties;

    public RefreshCookieService(RefreshTokenProperties properties) {
        this.properties = properties;
    }

    public void addRefreshCookie(HttpServletResponse response, String rawRefreshToken) {
        ResponseCookie cookie = ResponseCookie.from(properties.cookieName(), rawRefreshToken)
                .httpOnly(true)
                .secure(properties.cookieSecure())
                .sameSite(properties.sameSite())
                .path(properties.cookiePath())
                .maxAge(properties.ttl())
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    public void clearRefreshCookie(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from(properties.cookieName(), "")
                .httpOnly(true)
                .secure(properties.cookieSecure())
                .sameSite(properties.sameSite())
                .path(properties.cookiePath())
                .maxAge(0)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    public String issueCsrfCookie(HttpServletResponse response) {
        byte[] randomBytes = new byte[32];
        SECURE_RANDOM.nextBytes(randomBytes);
        String csrfToken = BASE64_URL_ENCODER.encodeToString(randomBytes);
        ResponseCookie cookie = ResponseCookie.from(properties.csrfCookieName(), csrfToken)
                .httpOnly(false)
                .secure(properties.cookieSecure())
                .sameSite(properties.sameSite())
                .path("/")
                .maxAge(properties.ttl())
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        return csrfToken;
    }

    public void clearCsrfCookie(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from(properties.csrfCookieName(), "")
                .httpOnly(false)
                .secure(properties.cookieSecure())
                .sameSite(properties.sameSite())
                .path("/")
                .maxAge(0)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    public CookieLookupResult extractRefreshCookieResult(HttpServletRequest request) {
        return extractUniqueCookieValue(request, properties.cookieName());
    }

    public CookieLookupResult extractCsrfCookieResult(HttpServletRequest request) {
        return extractUniqueCookieValue(request, properties.csrfCookieName());
    }

    public Optional<String> extractRefreshToken(HttpServletRequest request) {
        return switch (extractRefreshCookieResult(request)) {
            case CookieLookupResult.Present present -> Optional.of(present.value());
            case CookieLookupResult.Missing ignored -> Optional.empty();
            case CookieLookupResult.Ambiguous ignored -> Optional.empty();
        };
    }

    private CookieLookupResult extractUniqueCookieValue(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return CookieLookupResult.missing();
        }

        int matchCount = 0;
        String matchedValue = null;
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) {
                matchCount++;
                matchedValue = cookie.getValue();
            }
        }

        if (matchCount == 0) {
            return CookieLookupResult.missing();
        }
        if (matchCount > 1) {
            return CookieLookupResult.ambiguous();
        }
        if (matchedValue == null || matchedValue.isBlank()) {
            return CookieLookupResult.missing();
        }
        return CookieLookupResult.present(matchedValue);
    }

    public sealed interface CookieLookupResult permits
            CookieLookupResult.Present,
            CookieLookupResult.Missing,
            CookieLookupResult.Ambiguous {

        record Present(String value) implements CookieLookupResult {
        }

        record Missing() implements CookieLookupResult {
        }

        record Ambiguous() implements CookieLookupResult {
        }

        static CookieLookupResult present(String value) {
            return new Present(value);
        }

        static CookieLookupResult missing() {
            return new Missing();
        }

        static CookieLookupResult ambiguous() {
            return new Ambiguous();
        }
    }
}
