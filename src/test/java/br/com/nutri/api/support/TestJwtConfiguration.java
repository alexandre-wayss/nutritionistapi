package br.com.nutri.api.support;

import br.com.nutri.api.config.security.AuthProperties;
import br.com.nutri.api.config.security.JwtValidation;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/** Troca apenas a origem da chave pública; as regras de validação são as mesmas da produção. */
@TestConfiguration(proxyBeanMethods = false)
public class TestJwtConfiguration {

    @Bean
    @Primary
    JwtDecoder testJwtDecoder(AuthProperties auth) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(TestJwt.publicKey()).build();
        decoder.setJwtValidator(JwtValidation.validator(auth.issuer(), auth.audience()));
        return decoder;
    }
}
