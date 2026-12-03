package br.com.nutri.api.encounter;

public enum EncounterStatus {
    /** Pode ser editado livremente pelo profissional que o abriu. */
    DRAFT,
    /** Registro fechado: imutável; correções entram como adendos. */
    FINALIZED
}
