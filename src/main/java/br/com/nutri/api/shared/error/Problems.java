package br.com.nutri.api.shared.error;

import br.com.nutri.api.shared.web.RequestIdFilter;
import java.net.URI;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;

/** Monta ProblemDetail (RFC 9457) no formato padronizado da API. */
public final class Problems {

    /** Prefixo do campo "type". É um identificador estável, não um endereço navegável. */
    public static final String TYPE_PREFIX = "urn:problem-type:nutri:";

    private Problems() {}

    public static ProblemDetail of(HttpStatusCode status, String code, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create(TYPE_PREFIX + code));
        problem.setTitle(title);
        problem.setProperty("code", code);
        String requestId = RequestIdFilter.current();
        if (requestId != null) {
            problem.setProperty("requestId", requestId);
        }
        return problem;
    }
}
