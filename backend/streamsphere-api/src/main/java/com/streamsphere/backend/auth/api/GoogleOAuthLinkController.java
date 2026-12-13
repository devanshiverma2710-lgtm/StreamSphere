package com.streamsphere.backend.auth.api;

import com.streamsphere.backend.auth.application.GoogleOAuthAccountService;
import com.streamsphere.backend.auth.application.GoogleOAuthFlowException;
import com.streamsphere.backend.auth.security.GoogleOAuthConfig;
import com.streamsphere.backend.auth.security.StatelessOAuth2AuthorizationRequestRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth/oauth")
public class GoogleOAuthLinkController {

    private final GoogleOAuthAccountService googleOAuthAccountService;
    private final ObjectProvider<ClientRegistrationRepository> clientRegistrationRepositoryProvider;
    private final StatelessOAuth2AuthorizationRequestRepository authorizationRequestRepository;

    public GoogleOAuthLinkController(
            GoogleOAuthAccountService googleOAuthAccountService,
            ObjectProvider<ClientRegistrationRepository> clientRegistrationRepositoryProvider,
            StatelessOAuth2AuthorizationRequestRepository authorizationRequestRepository
    ) {
        this.googleOAuthAccountService = googleOAuthAccountService;
        this.clientRegistrationRepositoryProvider = clientRegistrationRepositoryProvider;
        this.authorizationRequestRepository = authorizationRequestRepository;
    }

    @PostMapping("/google/link")
    public ResponseEntity<Map<String, String>> initiateGoogleLink(
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        ClientRegistrationRepository clientRegistrations = clientRegistrationRepositoryProvider.getIfAvailable();
        if (clientRegistrations == null || clientRegistrations.findByRegistrationId("google") == null) {
            throw new GoogleOAuthFlowException("oauth_not_configured", "Google OAuth is not configured");
        }

        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());
        googleOAuthAccountService.assertCanInitiateLink(authenticatedUserId);

        OAuth2AuthorizationRequestResolver resolver =
                GoogleOAuthConfig.createPkceAuthorizationRequestResolver(clientRegistrations);
        OAuth2AuthorizationRequest authorizationRequest = resolver.resolve(request, "google");
        if (authorizationRequest == null) {
            throw new GoogleOAuthFlowException("oauth_not_configured", "Unable to build Google authorization request");
        }

        authorizationRequestRepository.saveLinkAuthorizationRequest(
                authorizationRequest,
                authenticatedUserId,
                response
        );

        return ResponseEntity.ok(Map.of("authorizationUrl", authorizationRequest.getAuthorizationRequestUri()));
    }
}
