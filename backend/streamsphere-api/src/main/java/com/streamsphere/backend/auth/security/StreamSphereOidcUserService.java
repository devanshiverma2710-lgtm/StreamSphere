package com.streamsphere.backend.auth.security;

import com.streamsphere.backend.user.domain.User;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

/**
 * Validates Google OIDC ID token identity claims (immutable sub, normalized email,
 * and email_verified == true) strictly from the cryptographically verified ID token.
 */
public class StreamSphereOidcUserService implements OAuth2UserService<OidcUserRequest, OidcUser> {

    private final OidcUserService delegate;

    public StreamSphereOidcUserService() {
        this.delegate = new OidcUserService();
        this.delegate.setRetrieveUserInfo(userRequest ->
                !userRequest.getIdToken().getClaims().containsKey("email")
        );
    }

    @Override
    public OidcUser loadUser(OidcUserRequest userRequest) throws OAuth2AuthenticationException {
        OidcIdToken idToken = userRequest.getIdToken();
        if (idToken == null || idToken.getSubject() == null || idToken.getSubject().isBlank()) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("invalid_id_token", "Google ID token is missing required sub claim", null)
            );
        }

        Boolean emailVerified = idToken.getClaimAsBoolean("email_verified");
        if (!Boolean.TRUE.equals(emailVerified)) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("email_not_verified", "Google account email is not verified", null)
            );
        }

        String normalizedEmail = User.normalizeEmail(idToken.getEmail());
        if (normalizedEmail == null || normalizedEmail.isBlank()) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("invalid_id_token", "Google ID token is missing email claim", null)
            );
        }

        return delegate.loadUser(userRequest);
    }
}
