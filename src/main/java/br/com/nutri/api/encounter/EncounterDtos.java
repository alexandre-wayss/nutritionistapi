package br.com.nutri.api.encounter;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Contrato público dos atendimentos. */
public final class EncounterDtos {

    private EncounterDtos() {}

    private static final int MAX_TEXT = 20_000;

    @Schema(name = "EncounterContent", description = "Registro clínico do atendimento. Todos os campos são opcionais.")
    public record Content(
            @Schema(description = "Anamnese", example = "Relata cansaço no fim da tarde. Sem doenças crônicas.")
            @Size(max = MAX_TEXT) String anamnesis,
            @Schema(description = "Objetivos", example = "Melhorar disposição e reduzir 3 kg em 3 meses.")
            @Size(max = MAX_TEXT) String goals,
            @Schema(description = "Hábitos", example = "Caminha 2x/semana. Dorme 6 h por noite.")
            @Size(max = MAX_TEXT) String habits,
            @Schema(description = "Restrições e alergias", example = "Intolerância à lactose.")
            @Size(max = MAX_TEXT) String restrictionsAndAllergies,
            @Schema(description = "Observações", example = "Prefere refeições rápidas no almoço.")
            @Size(max = MAX_TEXT) String observations,
            @Schema(description = "Avaliação", example = "IMC dentro da faixa de sobrepeso.")
            @Size(max = MAX_TEXT) String assessment,
            @Schema(description = "Conduta", example = "Plano alimentar com fracionamento em 5 refeições.")
            @Size(max = MAX_TEXT) String conduct) {

        EncounterContent toContent() {
            return new EncounterContent(clean(anamnesis), clean(goals), clean(habits), clean(restrictionsAndAllergies),
                    clean(observations), clean(assessment), clean(conduct));
        }

        static Content from(EncounterContent c) {
            return new Content(c.anamnesis(), c.goals(), c.habits(), c.restrictionsAndAllergies(), c.observations(),
                    c.assessment(), c.conduct());
        }

        private static String clean(String value) {
            return value == null || value.isBlank() ? null : value;
        }
    }

    @Schema(name = "EncounterCreateRequest")
    public record CreateRequest(
            @Schema(description = "Dia do atendimento. Se omitido, usa a data de hoje no fuso do consultório.",
                    example = "2026-03-15")
            LocalDate clinicalDate,
            @Schema(description = "Registro clínico inicial (opcional)") @Valid Content content) {}

    @Schema(name = "EncounterUpdateRequest", description = "Substitui data e conteúdo do rascunho.")
    public record UpdateRequest(
            @Schema(example = "2026-03-15") LocalDate clinicalDate,
            @Valid @NotNull Content content,
            @Schema(description = "Versão lida por último", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull Long version) {}

    @Schema(name = "VersionRequest", description = "Confirma a versão sobre a qual a ação é feita")
    public record VersionRequest(
            @Schema(example = "1", requiredMode = Schema.RequiredMode.REQUIRED) @NotNull Long version) {}

    @Schema(name = "AddendumCreateRequest")
    public record AddendumRequest(
            @Schema(description = "Texto da correção", example = "Correção: a intolerância é à lactose, não ao glúten.",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotBlank @Size(max = 10_000) String text) {}

    @Schema(name = "EncounterSummary", description = "Resumo do atendimento (sem conteúdo clínico)")
    public record Summary(UUID id, UUID patientId, UUID professionalUserId, EncounterStatus status,
            @Schema(example = "2026-03-15") LocalDate clinicalDate, Instant createdAt, Instant finalizedAt) {

        static Summary from(Encounter e) {
            return new Summary(e.getId(), e.getPatientId(), e.getProfessionalUserId(), e.getStatus(),
                    e.getClinicalDate(), e.getCreatedAt(), e.getFinalizedAt());
        }
    }

    @Schema(name = "AddendumResponse", description = "Adendo: correção identificada e datada")
    public record AddendumResponse(UUID id, UUID authorUserId, String text, Instant createdAt) {

        static AddendumResponse from(EncounterAddendum a) {
            return new AddendumResponse(a.getId(), a.getAuthorUserId(), a.getText(), a.getCreatedAt());
        }
    }

    @Schema(name = "EncounterResponse", description = "Atendimento completo com adendos")
    public record Response(UUID id, UUID patientId,
            @Schema(description = "Profissional que abriu o atendimento") UUID professionalUserId,
            EncounterStatus status,
            @Schema(description = "Data clínica", example = "2026-03-15") LocalDate clinicalDate,
            Content content,
            @Schema(description = "Momento do registro") Instant createdAt,
            Instant updatedAt,
            @Schema(description = "Momento da finalização") Instant finalizedAt,
            @Schema(example = "0") Long version,
            List<AddendumResponse> addenda) {

        static Response from(EncounterService.EncounterView view) {
            Encounter e = view.encounter();
            return new Response(e.getId(), e.getPatientId(), e.getProfessionalUserId(), e.getStatus(),
                    e.getClinicalDate(), Content.from(e.getContent()), e.getCreatedAt(), e.getUpdatedAt(),
                    e.getFinalizedAt(), e.getVersion(), view.addenda().stream().map(AddendumResponse::from).toList());
        }
    }
}
