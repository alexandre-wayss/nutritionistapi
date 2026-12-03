package br.com.nutri.api.identity;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/clinics/{clinicId}/memberships")
@Tag(name = "Vínculos", description = "Usuários vinculados ao consultório")
public class MembershipController {

    private final ClinicAccessService access;
    private final MembershipService service;

    public MembershipController(ClinicAccessService access, MembershipService service) {
        this.access = access;
        this.service = service;
    }

    @Schema(description = "Vínculo de um usuário com o consultório")
    public record MembershipResponse(UUID id, UUID userId, MembershipStatus status, Set<Role> roles,
            Instant updatedAt) {

        static MembershipResponse from(ClinicMembership membership) {
            return new MembershipResponse(membership.getId(), membership.getUserId(), membership.getStatus(),
                    membership.getRoles(), membership.getUpdatedAt());
        }
    }

    @GetMapping
    @Operation(operationId = "listMemberships", summary = "Listar vínculos do consultório",
            description = "Permissão: MEMBERSHIP_MANAGE (papel CLINIC_ADMIN). Ordenação: data de criação, depois id.")
    public List<MembershipResponse> list(@PathVariable UUID clinicId) {
        ClinicContext ctx = access.require(clinicId, Permission.MEMBERSHIP_MANAGE);
        return service.list(ctx).stream().map(MembershipResponse::from).toList();
    }

    @PostMapping("/{membershipId}/deactivate")
    @Operation(operationId = "deactivateMembership", summary = "Desativar vínculo",
            description = "Bloqueia imediatamente as próximas operações do usuário neste consultório. "
                    + "Permissão: MEMBERSHIP_MANAGE. Não é possível desativar o próprio vínculo.")
    @ApiResponse(responseCode = "409", description = "Tentativa de desativar o próprio vínculo (code: cannot-deactivate-self)")
    public MembershipResponse deactivate(@PathVariable UUID clinicId, @PathVariable UUID membershipId) {
        ClinicContext ctx = access.require(clinicId, Permission.MEMBERSHIP_MANAGE);
        return MembershipResponse.from(service.changeStatus(ctx, membershipId, MembershipStatus.INACTIVE));
    }

    @PostMapping("/{membershipId}/activate")
    @Operation(operationId = "activateMembership", summary = "Reativar vínculo", description = "Permissão: MEMBERSHIP_MANAGE.")
    public MembershipResponse activate(@PathVariable UUID clinicId, @PathVariable UUID membershipId) {
        ClinicContext ctx = access.require(clinicId, Permission.MEMBERSHIP_MANAGE);
        return MembershipResponse.from(service.changeStatus(ctx, membershipId, MembershipStatus.ACTIVE));
    }
}
