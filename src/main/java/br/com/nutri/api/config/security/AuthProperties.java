package br.com.nutri.api.config.security;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Como a API confia nos tokens do provedor OIDC (prefixo "app.auth").
 *
 * @param issuer     valor exato esperado no claim "iss"
 * @param jwkSetUri  endereço das chaves públicas do provedor, usadas para verificar a assinatura
 * @param audience   valor que precisa constar no claim "aud" (identifica esta API)
 */
@Validated
@ConfigurationProperties(prefix = "app.auth")
public record AuthProperties(@NotBlank String issuer, @NotBlank String jwkSetUri, @NotBlank String audience) {}
