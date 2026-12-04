package br.com.nutri.api.identity;

import java.util.EnumSet;
import java.util.Set;

/**
 * Papel de um usuário em um consultório. Cada papel concede um conjunto fixo de permissões.
 * O papel vem do vínculo no banco, nunca do token ou do corpo da requisição.
 */
public enum Role {
    /** Gerencia os próprios pacientes, registra atendimentos e publica planos. */
    NUTRITIONIST(EnumSet.of(Permission.PATIENT_MANAGE, Permission.RECORD_READ, Permission.RECORD_WRITE,
            Permission.DIET_PLAN_PUBLISH, Permission.FOOD_CATALOG_READ, Permission.FOOD_CATALOG_WRITE)),
    /** Administra usuários e consulta a auditoria. Não tem acesso clínico sem o papel NUTRITIONIST. */
    CLINIC_ADMIN(EnumSet.of(Permission.MEMBERSHIP_MANAGE, Permission.AUDIT_READ)),
    /** Reservado para a agenda (etapa 2). Ainda não concede nenhuma permissão. */
    RECEPTIONIST(EnumSet.noneOf(Permission.class));

    private final Set<Permission> permissions;

    Role(Set<Permission> permissions) {
        this.permissions = permissions;
    }

    public boolean grants(Permission permission) {
        return permissions.contains(permission);
    }
}
