package br.com.nutri.api.identity;

import br.com.nutri.api.audit.AuditService;
import br.com.nutri.api.shared.error.ApiException;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Ponto único de autorização por consultório (RF-01). Chamado no início de toda operação protegida.
 *
 * <ul>
 *   <li>Sem vínculo com o consultório (ou usuário desconhecido): 404, como se o consultório não existisse.</li>
 *   <li>Vínculo inativo ou papel sem a permissão: 403, registrado na auditoria.</li>
 * </ul>
 *
 * O vínculo é lido do banco a cada requisição, então desativar um vínculo bloqueia a próxima operação.
 */
@Service
public class ClinicAccessService {

    private final CurrentUserService currentUser;
    private final ClinicMembershipRepository memberships;
    private final AuditService audit;

    public ClinicAccessService(CurrentUserService currentUser, ClinicMembershipRepository memberships,
            AuditService audit) {
        this.currentUser = currentUser;
        this.memberships = memberships;
        this.audit = audit;
    }

    public ClinicContext require(UUID clinicId, Permission permission) {
        AppUser user = currentUser.find().orElseThrow(() -> ApiException.notFound("Consultório"));
        ClinicMembership membership = memberships.findByClinicIdAndUserId(clinicId, user.getId())
                .orElseThrow(() -> ApiException.notFound("Consultório"));

        if (!membership.isActive()) {
            audit.recordDenied(clinicId, user.getId(), "CLINIC", clinicId);
            throw ApiException.forbidden("membership-inactive", "Seu vínculo com este consultório está inativo.");
        }
        if (!membership.grants(permission)) {
            audit.recordDenied(clinicId, user.getId(), "PERMISSION_" + permission.name(), null);
            throw ApiException.forbidden("insufficient-permission",
                    "Seu papel neste consultório não permite esta operação.");
        }
        return new ClinicContext(clinicId, user.getId(), membership.getId(), membership.getRoles());
    }
}
