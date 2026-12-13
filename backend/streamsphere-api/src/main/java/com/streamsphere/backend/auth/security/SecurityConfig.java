package com.streamsphere.backend.auth.security;

import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.SecurityContext;
import com.streamsphere.backend.auth.application.GoogleOAuthAccountService;
import com.streamsphere.backend.auth.domain.RoleName;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.filter.CorsFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties({
        JwtProperties.class,
        AuthSecurityProperties.class,
        CorsProperties.class,
        RefreshTokenProperties.class
})
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    }

    @Bean
    public RefreshCookieService refreshCookieService(RefreshTokenProperties properties) {
        return new RefreshCookieService(properties);
    }

    @Bean
    public JwtKeyProvider jwtKeyProvider(JwtProperties jwtProperties) {
        return new JwtKeyProvider(jwtProperties);
    }

    @Bean
    public JwtEncoder jwtEncoder(JwtKeyProvider jwtKeyProvider) {
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(jwtKeyProvider.getSigningJwkSet()));
    }

    @Bean
    public JwtDecoder jwtDecoder(JwtKeyProvider jwtKeyProvider, JwtProperties jwtProperties) {
        ImmutableJWKSet<SecurityContext> jwkSource =
                new ImmutableJWKSet<>(jwtKeyProvider.getVerificationJwkSet());

        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSource(jwkSource)
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .build();

        OAuth2TokenValidator<Jwt> validator = new DelegatingOAuth2TokenValidator<>(List.of(
                new JwtTimestampValidator(Duration.ofSeconds(30)),
                new JwtIssuerValidator(jwtProperties.issuer()),
                new AudienceValidator(jwtProperties.audience())
        ));
        decoder.setJwtValidator(validator);
        return decoder;
    }

    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setPrincipalClaimName("sub");
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            List<String> rawRoles = jwt.getClaimAsStringList("roles");
            if (rawRoles == null || rawRoles.isEmpty()) {
                return List.of();
            }

            List<GrantedAuthority> authorities = new ArrayList<>();
            for (String rawRole : rawRoles) {
                if (rawRole == null || rawRole.isBlank()) {
                    continue;
                }
                try {
                    RoleName roleName = RoleName.valueOf(rawRole.trim().toUpperCase());
                    authorities.add(new SimpleGrantedAuthority("ROLE_" + roleName.name()));
                } catch (IllegalArgumentException ignored) {
                    // Ignore unknown role claims rather than granting unrecognized authorities.
                }
            }
            return authorities;
        });
        return converter;
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(CorsProperties corsProperties) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(corsProperties.allowedOrigins());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-CSRF-TOKEN", "X-XSRF-TOKEN"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtAuthenticationConverter jwtAuthenticationConverter,
            CorsConfigurationSource corsConfigurationSource,
            CorsProperties corsProperties,
            RefreshTokenProperties refreshTokenProperties,
            RefreshCookieService refreshCookieService,
            ObjectProvider<ClientRegistrationRepository> clientRegistrationRepositoryProvider,
            ObjectProvider<StatelessOAuth2AuthorizationRequestRepository> oauthAuthorizationRequestRepositoryProvider,
            ObjectProvider<OAuth2AuthorizedClientRepository> oauthAuthorizedClientRepositoryProvider,
            ObjectProvider<GoogleOAuthAccountService> googleOAuthAccountServiceProvider,
            ObjectProvider<GoogleOAuthProperties> googleOAuthPropertiesProvider
    ) throws Exception {
        CookieEndpointCsrfFilter cookieEndpointCsrfFilter = new CookieEndpointCsrfFilter(
                corsProperties,
                refreshTokenProperties,
                refreshCookieService
        );

        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/api/v1/health", "/actuator/health", "/api/v1/auth/csrf").permitAll()
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/auth/oauth2/authorization/**",
                                "/api/v1/auth/oauth2/callback/**"
                        ).permitAll()
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/auth/register",
                                "/api/v1/auth/login",
                                "/api/v1/auth/refresh",
                                "/api/v1/auth/logout"
                        ).permitAll()
                        .anyRequest().authenticated()
                )
                .addFilterBefore(cookieEndpointCsrfFilter, CorsFilter.class);

        ClientRegistrationRepository clientRegistrations = clientRegistrationRepositoryProvider.getIfAvailable();
        GoogleOAuthAccountService googleOAuthAccountService = googleOAuthAccountServiceProvider.getIfAvailable();
        StatelessOAuth2AuthorizationRequestRepository oauthRequestRepository =
                oauthAuthorizationRequestRepositoryProvider.getIfAvailable();
        OAuth2AuthorizedClientRepository oauthClientRepository =
                oauthAuthorizedClientRepositoryProvider.getIfAvailable();
        GoogleOAuthProperties googleOAuthProperties = googleOAuthPropertiesProvider.getIfAvailable();

        if (clientRegistrations != null
                && googleOAuthAccountService != null
                && oauthRequestRepository != null
                && oauthClientRepository != null
                && googleOAuthProperties != null) {
            StreamSphereOidcUserService oidcUserService = new StreamSphereOidcUserService();
            StreamSphereOAuth2SuccessHandler successHandler = new StreamSphereOAuth2SuccessHandler(
                    googleOAuthAccountService,
                    refreshCookieService,
                    googleOAuthProperties
            );
            StreamSphereOAuth2FailureHandler failureHandler = new StreamSphereOAuth2FailureHandler(
                    oauthRequestRepository,
                    googleOAuthProperties
            );

            http.oauth2Login(oauth2 -> oauth2
                    .clientRegistrationRepository(clientRegistrations)
                    .authorizedClientRepository(oauthClientRepository)
                    .authorizationEndpoint(authz -> authz
                            .authorizationRequestResolver(
                                    GoogleOAuthConfig.createPkceAuthorizationRequestResolver(clientRegistrations)
                            )
                            .authorizationRequestRepository(oauthRequestRepository)
                    )
                    .redirectionEndpoint(redir -> redir
                            .baseUri(GoogleOAuthConfig.CALLBACK_BASE_URI)
                    )
                    .userInfoEndpoint(userInfo -> userInfo
                            .oidcUserService(oidcUserService)
                    )
                    .successHandler(successHandler)
                    .failureHandler(failureHandler)
            );
        }

        return http
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter))
                        .authenticationEntryPoint((request, response, ex) ->
                                writeErrorResponse(
                                        response,
                                        HttpStatus.UNAUTHORIZED,
                                        "UNAUTHORIZED",
                                        "Authentication is required or your token is invalid"
                                )
                        )
                        .accessDeniedHandler((request, response, ex) ->
                                writeErrorResponse(
                                        response,
                                        HttpStatus.FORBIDDEN,
                                        "FORBIDDEN",
                                        "You do not have permission to perform this action"
                                )
                        )
                )
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, ex) ->
                                writeErrorResponse(
                                        response,
                                        HttpStatus.UNAUTHORIZED,
                                        "UNAUTHORIZED",
                                        "Authentication is required or your token is invalid"
                                )
                        )
                        .accessDeniedHandler((request, response, ex) ->
                                writeErrorResponse(
                                        response,
                                        HttpStatus.FORBIDDEN,
                                        "FORBIDDEN",
                                        "You do not have permission to perform this action"
                                )
                        )
                )
                .build();
    }

    private static void writeErrorResponse(
            HttpServletResponse response,
            HttpStatus status,
            String code,
            String message
    ) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(
                """
                {"status":%d,"code":"%s","message":"%s","timestamp":"%s"}
                """.formatted(status.value(), code, message, Instant.now())
        );
    }
}
