package br.com.nutri.api.identity;

import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;

/** Descobre quem é o usuário da requisição a partir do token já validado pelo Spring Security. */
@Service
public class CurrentUserService {

    private final AppUserRepository users;

    public CurrentUserService(AppUserRepository users) {
        this.users = users;
    }

    /** Vazio quando o token é válido, mas o usuário ainda não foi cadastrado na API. */
    public Optional<AppUser> find() {
        Jwt jwt = currentJwt();
        return users.findByIssuerAndSubject(jwt.getClaimAsString("iss"), jwt.getSubject());
    }

    private static Jwt currentJwt() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken token) {
            return token.getToken();
        }
        // Não deveria acontecer: as rotas /api exigem autenticação por JWT.
        throw new IllegalStateException("Requisição sem autenticação JWT");
    }
}
