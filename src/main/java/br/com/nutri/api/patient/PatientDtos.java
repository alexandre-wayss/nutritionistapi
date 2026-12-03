package br.com.nutri.api.patient;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Contrato público do cadastro de pacientes. Separado da entidade para não expor estruturas internas. */
public final class PatientDtos {

    private PatientDtos() {}

    private static final String PHONE_REGEX = "^[0-9+()\\-\\s]{8,30}$";

    @Schema(name = "PatientCreateRequest", description = "Dados para cadastrar um paciente")
    public record CreateRequest(
            @Schema(description = "Nome completo", example = "Maria Exemplo da Silva", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotBlank @Size(max = 200) String fullName,
            @Schema(description = "Data de nascimento (ISO 8601)", example = "1990-05-20")
            @Past LocalDate birthDate,
            @Schema(example = "maria.exemplo@exemplo.test") @Email @Size(max = 254) String email,
            @Schema(example = "+55 11 90000-0000") @Pattern(regexp = PHONE_REGEX) String phone) {

        Patient.PatientData toData() {
            return new Patient.PatientData(fullName, birthDate, email, phone);
        }
    }

    @Schema(name = "PatientUpdateRequest", description = "Substitui os dados do cadastro. Envie a version lida por último.")
    public record UpdateRequest(
            @Schema(example = "Maria Exemplo da Silva", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotBlank @Size(max = 200) String fullName,
            @Schema(example = "1990-05-20") @Past LocalDate birthDate,
            @Schema(example = "maria.exemplo@exemplo.test") @Email @Size(max = 254) String email,
            @Schema(example = "+55 11 90000-0000") @Pattern(regexp = PHONE_REGEX) String phone,
            @Schema(description = "Versão lida por último (controle de concorrência)", example = "0",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull Long version) {

        Patient.PatientData toData() {
            return new Patient.PatientData(fullName, birthDate, email, phone);
        }
    }

    @Schema(name = "PatientResponse", description = "Paciente")
    public record Response(
            UUID id,
            @Schema(example = "Maria Exemplo da Silva") String fullName,
            @Schema(example = "1990-05-20") LocalDate birthDate,
            @Schema(example = "maria.exemplo@exemplo.test") String email,
            @Schema(example = "+55 11 90000-0000") String phone,
            PatientStatus status,
            @Schema(description = "Profissional responsável (definido pelo servidor)") UUID responsibleUserId,
            Instant createdAt,
            Instant updatedAt,
            @Schema(description = "Preenchido quando arquivado") Instant archivedAt,
            @Schema(description = "Versão atual; envie-a ao editar", example = "0") Long version) {

        static Response from(Patient p) {
            return new Response(p.getId(), p.getFullName(), p.getBirthDate(), p.getEmail(), p.getPhone(),
                    p.getStatus(), p.getResponsibleUserId(), p.getCreatedAt(), p.getUpdatedAt(), p.getArchivedAt(),
                    p.getVersion());
        }
    }
}
