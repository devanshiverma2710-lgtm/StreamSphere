package com.streamsphere.backend.auth.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.util.Locale;

public class StreamSphereOAuth2FailureHandler implements AuthenticationFailureHandler {

    private final StatelessOAuth2AuthorizationRequestRepository authorizationRequestRepository;
    private final GoogleOAuthProperties properties;

    public StreamSphereOAuth2FailureHandler(
            StatelessOAuth2AuthorizationRequestRepository authorizationRequestRepository,
            GoogleOAuthProperties properties
    ) {
        this.authorizationRequestRepository = authorizationRequestRepository;
        this.properties = properties;
    }

    @Override
    public void onAuthenticationFailure(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException exception
    ) throws IOException {
        try {
            authorizationRequestRepository.clearAuthorizationRequestCookie(response);
            String errorCode = mapErrorCode(exception);
            String redirectUrl = UriComponentsBuilder.fromUriString(properties.frontendErrorUri())
                    .queryParam("error", errorCode)
                    .build(true)
                    .toUriString();
            response.sendRedirect(redirectUrl);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private String mapErrorCode(AuthenticationException exception) {
        if (!(exception instanceof OAuth2AuthenticationException oauthEx) || oauthEx.getError() == null) {
            return "oauth_failed";
        }
        String rawCode = oauthEx.getError().getErrorCode();
        if (rawCode == null) {
            return "oauth_failed";
        }
        return switch (rawCode) {
            case "access_denied" -> "oauth_cancelled";
            case "authorization_request_not_found", "invalid_state_parameter" -> "invalid_state";
            case "invalid_nonce" -> "invalid_nonce";
            case "email_not_verified" -> "email_not_verified";
            case "invalid_id_token" -> "invalid_id_token";
            case "invalid_token" -> {
                String msg = oauthEx.getError().getDescription();
                if (msg != null && msg.toLowerCase(Locale.ROOT).contains("nonce")) {
                    yield "invalid_nonce";
                }
                yield "invalid_id_token";
            }
            default -> "oauth_failed";
        };
    }
}
