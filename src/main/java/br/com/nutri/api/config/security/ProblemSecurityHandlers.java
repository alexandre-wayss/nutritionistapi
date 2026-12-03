package br.com.nutri.api.config.security;

import br.com.nutri.api.shared.error.ProblemWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.oauth2.server.resource.web.access.BearerTokenAccessDeniedHandler;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/**
 * Respostas 401 e 403 geradas pela camada de segurança, no mesmo formato problem+json do resto da API.
 * O cabeçalho WWW-Authenticate padrão do OAuth 2 é mantido.
 */
@Component
public class ProblemSecurityHandlers implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final BearerTokenAuthenticationEntryPoint bearerEntryPoint = new BearerTokenAuthenticationEntryPoint();
    private final BearerTokenAccessDeniedHandler bearerDeniedHandler = new BearerTokenAccessDeniedHandler();
    private final ProblemWriter problemWriter;

    public ProblemSecurityHandlers(ProblemWriter problemWriter) {
        this.problemWriter = problemWriter;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException authException) throws IOException {
        bearerEntryPoint.commence(request, response, authException);
        problemWriter.write(response, HttpStatus.UNAUTHORIZED, "unauthorized", "Não autenticado",
                "Credencial ausente, inválida ou expirada. Faça login novamente.");
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
            AccessDeniedException accessDeniedException) throws IOException {
        bearerDeniedHandler.handle(request, response, accessDeniedException);
        problemWriter.write(response, HttpStatus.FORBIDDEN, "forbidden", "Acesso negado",
                "Você não tem permissão para esta operação.");
    }
}
