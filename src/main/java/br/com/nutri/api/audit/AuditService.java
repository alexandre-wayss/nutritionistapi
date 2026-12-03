package br.com.nutri.api.audit;

import br.com.nutri.api.identity.ClinicContext;
import br.com.nutri.api.shared.web.RequestIdFilter;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Grava eventos de auditoria. Recebe só identificadores; nunca recebe conteúdo clínico. */
@Service
public class AuditService {

    private final AuditEventRepository repository;

    public AuditService(AuditEventRepository repository) {
        this.repository = repository;
    }

    /**
     * Registra uma ação bem-sucedida DENTRO da transação de negócio em andamento (MANDATORY):
     * a alteração clínica e seu evento são gravados juntos, ou nenhum dos dois.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordSuccess(ClinicContext ctx, AuditAction action, String resourceType, UUID resourceId) {
        repository.save(new AuditEvent(ctx.clinicId(), ctx.userId(), action, resourceType, resourceId,
                AuditOutcome.SUCCESS, RequestIdFilter.current()));
    }

    /** Registra um acesso negado numa transação própria, para que o registro sobreviva ao erro da requisição. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordDenied(UUID clinicId, UUID actorUserId, String resourceType, UUID resourceId) {
        repository.save(new AuditEvent(clinicId, actorUserId, AuditAction.ACCESS_DENIED, resourceType, resourceId,
                AuditOutcome.DENIED, RequestIdFilter.current()));
    }
}
