package br.com.nutri.api.identity;

import java.util.EnumSet;
import java.util.Set;

/**
 * Papel de um usuário em um consultório. Cada papel concede um conjunto fixo de permissões.
 * O papel vem do vínculo no banco, nunca do token ou do corpo da requisição.
 */
public enum Role {
    /** Gerencia os próprios pacientes, agenda, atendimento e planos. */
    NUTRITIONIST(EnumSet.of(Permission.PATIENT_MANAGE, Permission.RECORD_READ, Permission.RECORD_WRITE,
            Permission.DIET_PLAN_PUBLISH, Permission.FOOD_CATALOG_READ, Permission.FOOD_CATALOG_WRITE,
            Permission.SCHEDULE_READ, Permission.SCHEDULE_CONFIGURE, Permission.APPOINTMENT_MANAGE)),
    /** Administra usuários, horários do consultório e consulta a auditoria. Sem acesso clínico nem à agenda de pacientes. */
    CLINIC_ADMIN(EnumSet.of(Permission.MEMBERSHIP_MANAGE, Permission.AUDIT_READ,
            Permission.SCHEDULE_READ, Permission.SCHEDULE_CONFIGURE)),
    /** Reservado para o perfil de equipe/recepção (RF-11). Ainda não concede nenhuma permissão. */
    RECEPTIONIST(EnumSet.noneOf(Permission.class));

    private final Set<Permission> permissions;

    Role(Set<Permission> permissions) {
        this.permissions = permissions;
    }

    public boolean grants(Permission permission) {
        return permissions.contains(permission);
    }
}
