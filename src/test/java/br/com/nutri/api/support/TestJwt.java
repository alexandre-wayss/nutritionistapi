package br.com.nutri.api.support;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

/**
 * Emite tokens JWT assinados por uma chave RSA gerada em memória, imitando o provedor OIDC.
 * Permite testar assinatura, emissor, audiência e validade sem subir o Keycloak.
 */
public final class TestJwt {

    public static final String ISSUER = "https://issuer.test/realms/nutri";
    public static final String AUDIENCE = "nutritionist-api";

    private static final KeyPair KEY_PAIR = generate();
    private static final KeyPair OTHER_KEY_PAIR = generate();

    private TestJwt() {}

    public static RSAPublicKey publicKey() {
        return (RSAPublicKey) KEY_PAIR.getPublic();
    }

    public static Builder forSubject(String subject) {
        return new Builder(subject);
    }

    public static final class Builder {
        private final String subject;
        private String issuer = ISSUER;
        private String audience = AUDIENCE;
        private Instant expiresAt = Instant.now().plus(Duration.ofMinutes(5));
        private boolean signWithOtherKey;

        private Builder(String subject) {
            this.subject = subject;
        }

        public Builder issuer(String value) {
            this.issuer = value;
            return this;
        }

        public Builder audience(String value) {
            this.audience = value;
            return this;
        }

        public Builder expiresAt(Instant value) {
            this.expiresAt = value;
            return this;
        }

        public Builder signedWithUnknownKey() {
            this.signWithOtherKey = true;
            return this;
        }

        public String build() {
            JWTClaimsSet claims = new JWTClaimsSet.Builder()
                    .subject(subject)
                    .issuer(issuer)
                    .audience(audience)
                    .issueTime(Date.from(expiresAt.minus(Duration.ofMinutes(5))))
                    .expirationTime(Date.from(expiresAt))
                    .build();
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test").build(), claims);
            try {
                jwt.sign(new RSASSASigner((signWithOtherKey ? OTHER_KEY_PAIR : KEY_PAIR).getPrivate()));
            } catch (JOSEException e) {
                throw new IllegalStateException(e);
            }
            return jwt.serialize();
        }

        public String bearer() {
            return "Bearer " + build();
        }
    }

    private static KeyPair generate() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
