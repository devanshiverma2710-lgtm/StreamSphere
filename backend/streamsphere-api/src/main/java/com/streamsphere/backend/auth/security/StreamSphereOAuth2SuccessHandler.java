package com.streamsphere.backend.auth.security;

import com.streamsphere.backend.auth.application.GoogleOAuthAccountService;
import com.streamsphere.backend.auth.application.GoogleOAuthAccountService.GoogleLoginResult;
import com.streamsphere.backend.auth.application.GoogleOAuthAccountService.VerifiedGoogleIdentity;
import com.streamsphere.backend.auth.application.GoogleOAuthFlowException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;

public class StreamSphereOAuth2SuccessHandler implements AuthenticationSuccessHandler {

    private final GoogleOAuthAccountService googleOAuthAccountService;
    private final RefreshCookieService refreshCookieService;
    private final GoogleOAuthProperties properties;

    public StreamSphereOAuth2SuccessHandler(
            GoogleOAuthAccountService googleOAuthAccountService,
            RefreshCookieService refreshCookieService,
            GoogleOAuthProperties properties
    ) {
        this.googleOAuthAccountService = googleOAuthAccountService;
        this.refreshCookieService = refreshCookieService;
        this.properties = properties;
    }

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication
    ) throws IOException {
        try {
            Object attr = request.getAttribute(
                    StatelessOAuth2AuthorizationRequestRepository.FLOW_CONTEXT_REQUEST_ATTRIBUTE
            );
            if (!(attr instanceof OAuthFlowContext flowContext)) {
                redirectError(response, "invalid_state");
                return;
            }

            if (!(authentication.getPrincipal() instanceof OidcUser oidcUser)) {
                redirectError(response, "invalid_id_token");
                return;
            }

            OidcIdToken idToken = oidcUser.getIdToken();
            if (idToken == null || !Boolean.TRUE.equals(idToken.getClaimAsBoolean("email_verified"))) {
                redirectError(response, "email_not_verified");
                return;
            }

            VerifiedGoogleIdentity identity = new VerifiedGoogleIdentity(
                    idToken.getSubject(),
                    idToken.getEmail(),
                    idToken.getFullName(),
                    idToken.getPicture()
            );

            if (flowContext.flowType() == OAuthFlowContext.FlowType.LINK) {
                if (flowContext.linkUserId() == null) {
                    redirectError(response, "invalid_state");
                    return;
                }
                googleOAuthAccountService.completeLink(flowContext.linkUserId(), identity);
                String redirectUrl = UriComponentsBuilder.fromUriString(properties.frontendLinkSuccessUri())
                        .queryParam("status", "linked")
                        .build(true)
                        .toUriString();
                response.sendRedirect(redirectUrl);
                return;
            }

            GoogleLoginResult loginResult = googleOAuthAccountService.completeLogin(
                    identity,
                    request.getHeader("User-Agent"),
                    request.getRemoteAddr()
            );

            refreshCookieService.addRefreshCookie(response, loginResult.rawRefreshToken());
            refreshCookieService.issueCsrfCookie(response);

            String redirectUrl = UriComponentsBuilder.fromUriString(properties.frontendSuccessUri())
                    .queryParam("status", "success")
                    .build(true)
                    .toUriString();
            response.sendRedirect(redirectUrl);
        } catch (GoogleOAuthFlowException ex) {
            redirectError(response, ex.getErrorCode());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void redirectError(HttpServletResponse response, String errorCode) throws IOException {
        String redirectUrl = UriComponentsBuilder.fromUriString(properties.frontendErrorUri())
                .queryParam("error", errorCode)
                .build(true)
                .toUriString();
        response.sendRedirect(redirectUrl);
    }
}
