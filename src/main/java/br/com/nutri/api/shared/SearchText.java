package br.com.nutri.api.shared;

import java.text.Normalizer;
import java.util.Locale;

/** Normaliza texto para busca: sem acentos, minúsculo e com espaços simples ("José  Silva" → "jose silva"). */
public final class SearchText {

    private SearchText() {}

    public static String normalize(String text) {
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .trim()
                .replaceAll("\\s+", " ");
    }

    /** Monta um padrão LIKE "contém", escapando os curingas digitados pelo usuário (\ é o escape). */
    public static String containsPattern(String text) {
        String escaped = normalize(text).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
