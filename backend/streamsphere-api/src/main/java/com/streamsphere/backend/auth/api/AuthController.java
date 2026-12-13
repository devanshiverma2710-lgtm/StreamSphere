package com.streamsphere.backend.auth.api;

import com.streamsphere.backend.auth.application.AuthService;
import com.streamsphere.backend.auth.application.RefreshTokenService;
import com.streamsphere.backend.auth.security.RefreshCookieService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final RefreshTokenService refreshTokenService;
    private final RefreshCookieService refreshCookieService;

    public AuthController(
            AuthService authService,
            RefreshTokenService refreshTokenService,
            RefreshCookieService refreshCookieService
    ) {
        this.authService = authService;
        this.refreshTokenService = refreshTokenService;
        this.refreshCookieService = refreshCookieService;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(
            @Valid @RequestBody RegisterRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        RefreshTokenService.IssuedSession session = authService.register(
                request,
                httpRequest.getHeader("User-Agent"),
                httpRequest.getRemoteAddr()
        );
        refreshCookieService.addRefreshCookie(httpResponse, session.rawRefreshToken());
        refreshCookieService.issueCsrfCookie(httpResponse);
        return ResponseEntity.status(HttpStatus.CREATED).body(session.authResponse());
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        RefreshTokenService.IssuedSession session = authService.login(
                request,
                httpRequest.getHeader("User-Agent"),
                httpRequest.getRemoteAddr()
        );
        refreshCookieService.addRefreshCookie(httpResponse, session.rawRefreshToken());
        refreshCookieService.issueCsrfCookie(httpResponse);
        return ResponseEntity.ok(session.authResponse());
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        try {
            RefreshTokenService.IssuedSession session = refreshTokenService.rotate(httpRequest);
            refreshCookieService.addRefreshCookie(httpResponse, session.rawRefreshToken());
            refreshCookieService.issueCsrfCookie(httpResponse);
            return ResponseEntity.ok(session.authResponse());
        } catch (RuntimeException ex) {
            refreshCookieService.clearRefreshCookie(httpResponse);
            refreshCookieService.clearCsrfCookie(httpResponse);
            throw ex;
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        refreshTokenService.logout(httpRequest);
        refreshCookieService.clearRefreshCookie(httpResponse);
        refreshCookieService.clearCsrfCookie(httpResponse);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/logout-all")
    public ResponseEntity<Void> logoutAll(
            @AuthenticationPrincipal Jwt jwt,
            HttpServletResponse httpResponse
    ) {
        UUID userId = UUID.fromString(jwt.getSubject());
        refreshTokenService.logoutAll(userId);
        refreshCookieService.clearRefreshCookie(httpResponse);
        refreshCookieService.clearCsrfCookie(httpResponse);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/csrf")
    public ResponseEntity<Map<String, String>> csrf(HttpServletResponse httpResponse) {
        String token = refreshCookieService.issueCsrfCookie(httpResponse);
        return ResponseEntity.ok(Map.of("csrfToken", token));
    }

    @GetMapping("/me")
    public ResponseEntity<AuthUserDto> getCurrentUser(@AuthenticationPrincipal Jwt jwt) {
        UUID userId = UUID.fromString(jwt.getSubject());
        return ResponseEntity.ok(authService.getCurrentUser(userId));
    }
}
