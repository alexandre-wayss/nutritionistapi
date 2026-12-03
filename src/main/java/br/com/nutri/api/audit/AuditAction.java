package br.com.nutri.api.audit;

/** Ações registradas na trilha de auditoria. Os nomes são estáveis: o front-end e relatórios dependem deles. */
public enum AuditAction {
    ACCESS_DENIED,
    MEMBERSHIP_ACTIVATED,
    MEMBERSHIP_DEACTIVATED,
    AUDIT_TRAIL_READ,
    PATIENT_CREATED,
    PATIENT_READ,
    PATIENT_SEARCHED,
    PATIENT_UPDATED,
    PATIENT_ARCHIVED,
    PATIENT_REACTIVATED,
    ENCOUNTER_CREATED,
    ENCOUNTER_LISTED,
    ENCOUNTER_READ,
    ENCOUNTER_UPDATED,
    ENCOUNTER_FINALIZED,
    ENCOUNTER_ADDENDUM_ADDED
}
