package br.com.nutri.api.shared;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Relógio da aplicação. O PostgreSQL guarda instantes com precisão de microssegundos; truncar aqui faz o valor
 * devolvido logo após gravar ser idêntico ao lido depois.
 */
public final class Times {

    private Times() {}

    public static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public static Instant truncate(Instant instant) {
        return instant == null ? null : instant.truncatedTo(ChronoUnit.MICROS);
    }
}
