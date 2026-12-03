package br.com.nutri.api.identity;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me")
@Tag(name = "Usuário atual", description = "Quem está autenticado e a quais consultórios tem acesso")
public class MeController {

    private final CurrentUserService currentUser;
    private final ClinicMembershipRepository memberships;
    private final ClinicRepository clinics;

    public MeController(CurrentUserService currentUser, ClinicMembershipRepository memberships,
            ClinicRepository clinics) {
        this.currentUser = currentUser;
        this.memberships = memberships;
        this.clinics = clinics;
    }

    @Schema(description = "Usuário autenticado")
    public record MeResponse(
            @Schema(description = "Identificador do usuário na API; nulo se o login é válido mas o usuário não foi cadastrado")
            UUID userId,
            @Schema(example = "Ana Exemplo") String displayName,
            @Schema(description = "Consultórios com vínculo ATIVO") List<MembershipSummary> memberships) {}

    @Schema(description = "Vínculo ativo com um consultório")
    public record MembershipSummary(UUID clinicId, @Schema(example = "Consultório Exemplo A") String clinicName,
            Set<Role> roles) {}

    @GetMapping
    @Transactional(readOnly = true)
    @Operation(operationId = "getMe", summary = "Dados do usuário autenticado",
            description = "Use após o login para descobrir o clinicId usado nas demais rotas. Qualquer usuário autenticado.")
    public MeResponse me() {
        return currentUser.find().map(user -> {
            List<ClinicMembership> active = memberships.findByUserIdAndStatus(user.getId(), MembershipStatus.ACTIVE);
            Map<UUID, Clinic> clinicsById = clinics.findAllById(active.stream().map(ClinicMembership::getClinicId).toList())
                    .stream().collect(Collectors.toMap(Clinic::getId, Function.identity()));
            List<MembershipSummary> summaries = active.stream()
                    .map(m -> new MembershipSummary(m.getClinicId(), clinicsById.get(m.getClinicId()).getName(),
                            m.getRoles()))
                    .toList();
            return new MeResponse(user.getId(), user.getDisplayName(), summaries);
        }).orElseGet(() -> new MeResponse(null, null, List.of()));
    }
}
