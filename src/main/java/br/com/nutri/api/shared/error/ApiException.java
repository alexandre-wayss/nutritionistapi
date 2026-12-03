package br.com.nutri.api.shared.error;

import org.springframework.http.HttpStatus;

/**
 * Erro de aplicação com status HTTP e código estável. Vira uma resposta application/problem+json.
 * O {@code code} é em inglês e não muda (o front-end pode traduzi-lo); title e detail são textos para pessoas.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final String title;

    public ApiException(HttpStatus status, String code, String title, String detail) {
        super(detail);
        this.status = status;
        this.code = code;
        this.title = title;
    }

    /** Recurso ausente OU pertencente a outro consultório: as duas situações respondem igual (RF-01). */
    public static ApiException notFound(String resourceLabel) {
        return new ApiException(HttpStatus.NOT_FOUND, "not-found", "Recurso não encontrado",
                resourceLabel + " não encontrado(a).");
    }

    public static ApiException forbidden(String code, String detail) {
        return new ApiException(HttpStatus.FORBIDDEN, code, "Acesso negado", detail);
    }

    public static ApiException conflict(String code, String detail) {
        return new ApiException(HttpStatus.CONFLICT, code, "Conflito com o estado atual", detail);
    }

    public static ApiException badRequest(String code, String detail) {
        return new ApiException(HttpStatus.BAD_REQUEST, code, "Requisição inválida", detail);
    }

    /** Edição feita sobre uma versão desatualizada do recurso (controle otimista de concorrência). */
    public static ApiException staleVersion() {
        return conflict("stale-version",
                "O recurso foi alterado por outra operação. Recarregue os dados e tente novamente.");
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public String getTitle() {
        return title;
    }
}
