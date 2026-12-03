package br.com.nutri.api.identity;

import java.util.Set;
import java.util.UUID;

/**
 * Resultado de uma verificação de acesso bem-sucedida: quem está agindo, em qual consultório e com quais papéis.
 * Só o {@link ClinicAccessService} cria este objeto; os serviços de negócio o recebem como prova de autorização
 * e filtram todas as consultas por {@code clinicId} (e, nos dados clínicos, pelo profissional responsável).
 */
public record ClinicContext(UUID clinicId, UUID userId, UUID membershipId, Set<Role> roles) {}
