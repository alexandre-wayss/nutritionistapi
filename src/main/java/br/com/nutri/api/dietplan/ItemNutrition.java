package br.com.nutri.api.dietplan;

import java.math.BigDecimal;
import java.util.List;

/**
 * Cópia dos nutrientes de um item, calculada ao salvar o rascunho (RF-09). Guarda a fonte e a versão do alimento
 * e as gramas usadas, para que a conta possa ser conferida. Em planos publicados fica congelada.
 */
public record ItemNutrition(String sourceCode, String sourceVersion, BigDecimal grams, List<Amount> nutrients) {

    /** Quantidade de um nutriente neste item, na unidade do catálogo (kcal, g ou mg). */
    public record Amount(String code, BigDecimal amount) {}
}
