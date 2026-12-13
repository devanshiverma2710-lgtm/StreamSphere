package com.streamsphere.backend.auth.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * Loads the active RS256 signing keypair and active/previous public verification keys.
 *
 * <p>Production environments must provide PEM keys via environment variables.
 * Ephemeral in-memory key generation is permitted only when
 * {@code streamsphere.security.jwt.allow-ephemeral-dev-key=true} (dev/test profiles).
 */
public class JwtKeyProvider {

    private static final Logger log = LoggerFactory.getLogger(JwtKeyProvider.class);

    private final RSAKey activeSigningKey;
    private final JWKSet verificationJwkSet;

    public JwtKeyProvider(JwtProperties properties) {
        this.activeSigningKey = resolveActiveSigningKey(properties);
        this.verificationJwkSet = buildVerificationJwkSet(this.activeSigningKey, properties);
    }

    public String getActiveKeyId() {
        return activeSigningKey.getKeyID();
    }

    public JWKSet getSigningJwkSet() {
        return new JWKSet(activeSigningKey);
    }

    public JWKSet getVerificationJwkSet() {
        return verificationJwkSet;
    }

    private static RSAKey resolveActiveSigningKey(JwtProperties properties) {
        boolean hasPrivate = hasText(properties.activePrivateKeyPem());
        boolean hasPublic = hasText(properties.activePublicKeyPem());

        if (hasPrivate && hasPublic) {
            String kid = hasText(properties.activeKeyId())
                    ? properties.activeKeyId().trim()
                    : "streamsphere-active";
            RSAPublicKey publicKey = parsePublicKey(properties.activePublicKeyPem());
            RSAPrivateKey privateKey = parsePrivateKey(properties.activePrivateKeyPem());
            return buildRsaJwk(kid, publicKey, privateKey);
        }

        if (hasPrivate != hasPublic) {
            throw new IllegalStateException(
                    "Both JWT active-private-key-pem and active-public-key-pem must be configured together."
            );
        }

        if (!properties.allowEphemeralDevKey()) {
            throw new IllegalStateException(
                    "JWT signing keys must be configured when allow-ephemeral-dev-key is false."
            );
        }

        String devKid = hasText(properties.activeKeyId())
                ? properties.activeKeyId().trim()
                : "streamsphere-dev-ephemeral";
        log.warn("Generating ephemeral 2048-bit RSA keypair for JWT signing (kid={}) in dev/test mode.", devKid);
        KeyPair keyPair = generateRsaKeyPair();
        return buildRsaJwk(devKid, (RSAPublicKey) keyPair.getPublic(), (RSAPrivateKey) keyPair.getPrivate());
    }

    private static JWKSet buildVerificationJwkSet(RSAKey activeKey, JwtProperties properties) {
        List<JWK> keys = new ArrayList<>();
        keys.add(activeKey.toPublicJWK());

        for (JwtProperties.VerificationKey prev : properties.previousPublicKeys()) {
            if (prev == null || !hasText(prev.kid()) || !hasText(prev.publicKeyPem())) {
                continue;
            }
            RSAPublicKey prevPublicKey = parsePublicKey(prev.publicKeyPem());
            keys.add(buildPublicRsaJwk(prev.kid().trim(), prevPublicKey));
        }

        return new JWKSet(keys);
    }

    private static RSAKey buildRsaJwk(String kid, RSAPublicKey publicKey, RSAPrivateKey privateKey) {
        return new RSAKey.Builder(publicKey)
                .privateKey(privateKey)
                .keyID(kid)
                .keyUse(KeyUse.SIGNATURE)
                .algorithm(JWSAlgorithm.RS256)
                .build();
    }

    private static RSAKey buildPublicRsaJwk(String kid, RSAPublicKey publicKey) {
        return new RSAKey.Builder(publicKey)
                .keyID(kid)
                .keyUse(KeyUse.SIGNATURE)
                .algorithm(JWSAlgorithm.RS256)
                .build();
    }

    private static KeyPair generateRsaKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("RSA algorithm unavailable", ex);
        }
    }

    public static RSAPublicKey parsePublicKey(String pem) {
        try {
            byte[] der = decodePem(pem, "PUBLIC KEY");
            return (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
        } catch (NoSuchAlgorithmException | InvalidKeySpecException ex) {
            throw new IllegalStateException("Invalid RSA X.509 public key PEM", ex);
        }
    }

    public static RSAPrivateKey parsePrivateKey(String pem) {
        try {
            byte[] der = decodePem(pem, "PRIVATE KEY");
            return (RSAPrivateKey) KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
        } catch (NoSuchAlgorithmException | InvalidKeySpecException ex) {
            throw new IllegalStateException("Invalid RSA PKCS#8 private key PEM", ex);
        }
    }

    private static byte[] decodePem(String pem, String type) {
        String normalized = pem
                .replace("\\n", "\n")
                .replace("-----BEGIN " + type + "-----", "")
                .replace("-----END " + type + "-----", "")
                .replaceAll("\\s+", "");
        return Base64.getDecoder().decode(normalized);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
