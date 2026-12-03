package br.com.nutri.api.identity;

/** Ações protegidas. Toda rota de negócio exige uma permissão explícita (negado por padrão). */
public enum Permission {
    PATIENT_MANAGE,
    RECORD_READ,
    RECORD_WRITE,
    DIET_PLAN_PUBLISH,
    FOOD_CATALOG_READ,
    MEMBERSHIP_MANAGE,
    AUDIT_READ
}
