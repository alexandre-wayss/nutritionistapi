package br.com.nutri.api.dietplan;

public enum DietPlanStatus {
    /** Em elaboração: pode ser editado, apagado ou publicado. */
    DRAFT,
    /** Versão publicada: imutável. A mais recente é a vigente (current = true). */
    PUBLISHED
}
