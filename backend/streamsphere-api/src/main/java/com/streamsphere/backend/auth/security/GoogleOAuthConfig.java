package com.streamsphere.backend.auth.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenDecoderFactory;
import org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenValidator;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoderFactory;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.core.Authentication;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@Configuration
@EnableConfigurationProperties(GoogleOAuthProperties.class)
public class GoogleOAuthConfig {

    public static final String AUTHORIZATION_BASE_URI = "/api/v1/auth/oauth2/authorization";
    public static final String CALLBACK_BASE_URI = "/api/v1/auth/oauth2/callback/*";
    public static final String CALLBACK_REDIRECT_TEMPLATE = "{baseUrl}/api/v1/auth/oauth2/callback/{registrationId}";

    @Bean
    @ConditionalOnProperty(
            prefix = "streamsphere.security.oauth2.google",
            name = {"client-id", "client-secret"}
    )
    public ClientRegistrationRepository clientRegistrationRepository(GoogleOAuthProperties properties) {
        GoogleOAuthProperties.GoogleClient google = properties.google();
        if (!google.isConfigured()) {
            throw new IllegalStateException("Google OAuth client-id and client-secret must not be blank");
        }

        ClientRegistration registration = CommonOAuth2Provider.GOOGLE.getBuilder("google")
                .clientId(google.clientId())
                .clientSecret(google.clientSecret())
                .redirectUri(CALLBACK_REDIRECT_TEMPLATE)
                .scope("openid", "profile", "email")
                .authorizationUri(google.authorizationUri())
                .tokenUri(google.tokenUri())
                .userInfoUri(google.userInfoUri())
                .jwkSetUri(google.jwkSetUri())
                .issuerUri(google.issuerUri())
                .build();

        return new InMemoryClientRegistrationRepository(registration);
    }

    @Bean
    public JwtDecoderFactory<ClientRegistration> oidcIdTokenDecoderFactory() {
        OidcIdTokenDecoderFactory factory = new OidcIdTokenDecoderFactory();
        factory.setJwtValidatorFactory(clientRegistration -> {
            List<OAuth2TokenValidator<Jwt>> validators = new ArrayList<>();
            validators.add(new JwtTimestampValidator(Duration.ofSeconds(30)));
            String issuerUri = clientRegistration.getProviderDetails().getIssuerUri();
            if (issuerUri != null && !issuerUri.isBlank()) {
                validators.add(new JwtIssuerValidator(issuerUri));
            }
            validators.add(new AudienceValidator(clientRegistration.getClientId()));
            validators.add(new OidcIdTokenValidator(clientRegistration));
            return new DelegatingOAuth2TokenValidator<>(validators);
        });
        return factory;
    }

    @Bean
    public StatelessOAuth2AuthorizationRequestRepository statelessOAuth2AuthorizationRequestRepository(
            GoogleOAuthProperties properties,
            JsonMapper jsonMapper
    ) {
        return new StatelessOAuth2AuthorizationRequestRepository(properties, jsonMapper);
    }

    @Bean
    public OAuth2AuthorizedClientRepository statelessOAuth2AuthorizedClientRepository() {
        return new OAuth2AuthorizedClientRepository() {
            @Override
            public <T extends OAuth2AuthorizedClient> T loadAuthorizedClient(
                    String clientRegistrationId,
                    Authentication principal,
                    HttpServletRequest request
            ) {
                return null;
            }

            @Override
            public void saveAuthorizedClient(
                    OAuth2AuthorizedClient authorizedClient,
                    Authentication principal,
                    HttpServletRequest request,
                    HttpServletResponse response
            ) {
                // Intentionally stateless: Google tokens are not persisted in HttpSession.
            }

            @Override
            public void removeAuthorizedClient(
                    String clientRegistrationId,
                    Authentication principal,
                    HttpServletRequest request,
                    HttpServletResponse response
            ) {
                // No-op in stateless mode.
            }
        };
    }

    @Bean
    public OAuth2AuthorizedClientService noopOAuth2AuthorizedClientService() {
        return new OAuth2AuthorizedClientService() {
            @Override
            public <T extends OAuth2AuthorizedClient> T loadAuthorizedClient(String clientRegistrationId, String principalName) {
                return null;
            }

            @Override
            public void saveAuthorizedClient(OAuth2AuthorizedClient authorizedClient, Authentication principal) {
                // Intentionally not storing Google access tokens in memory.
            }

            @Override
            public void removeAuthorizedClient(String clientRegistrationId, String principalName) {
                // No-op.
            }
        };
    }

    public static OAuth2AuthorizationRequestResolver createPkceAuthorizationRequestResolver(
            ClientRegistrationRepository clientRegistrationRepository
    ) {
        DefaultOAuth2AuthorizationRequestResolver resolver =
                new DefaultOAuth2AuthorizationRequestResolver(
                        clientRegistrationRepository,
                        AUTHORIZATION_BASE_URI
                );
        resolver.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());
        return resolver;
    }
}
