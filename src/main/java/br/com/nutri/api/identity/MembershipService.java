package br.com.nutri.api.identity;

import br.com.nutri.api.audit.AuditAction;
import br.com.nutri.api.audit.AuditService;
import br.com.nutri.api.shared.error.ApiException;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MembershipService {

    private final ClinicMembershipRepository memberships;
    private final AuditService audit;

    public MembershipService(ClinicMembershipRepository memberships, AuditService audit) {
        this.memberships = memberships;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<ClinicMembership> list(ClinicContext ctx) {
        return memberships.findByClinicIdOrderByCreatedAtAscIdAsc(ctx.clinicId());
    }

    @Transactional
    public ClinicMembership changeStatus(ClinicContext ctx, UUID membershipId, MembershipStatus newStatus) {
        ClinicMembership membership = memberships.findByIdAndClinicId(membershipId, ctx.clinicId())
                .orElseThrow(() -> ApiException.notFound("Vínculo"));
        if (membership.getId().equals(ctx.membershipId()) && newStatus == MembershipStatus.INACTIVE) {
            // Evita que o administrador se tranque para fora do próprio consultório.
            throw ApiException.conflict("cannot-deactivate-self", "Você não pode desativar o seu próprio vínculo.");
        }
        if (membership.getStatus() != newStatus) {
            membership.changeStatus(newStatus);
            AuditAction action = newStatus == MembershipStatus.ACTIVE
                    ? AuditAction.MEMBERSHIP_ACTIVATED
                    : AuditAction.MEMBERSHIP_DEACTIVATED;
            audit.recordSuccess(ctx, action, "MEMBERSHIP", membership.getId());
        }
        return membership;
    }
}
