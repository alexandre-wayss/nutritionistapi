package br.com.nutri.api.audit;

import br.com.nutri.api.identity.ClinicContext;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditQueryService {

    private final AuditEventRepository repository;
    private final AuditService auditService;

    public AuditQueryService(AuditEventRepository repository, AuditService auditService) {
        this.repository = repository;
        this.auditService = auditService;
    }

    /** Busca na trilha do consultório do contexto. Ler a trilha também é auditado. */
    @Transactional
    public Page<AuditEvent> search(ClinicContext ctx, AuditAction action, UUID resourceId, Instant from, Instant to,
            Pageable pageable) {
        auditService.recordSuccess(ctx, AuditAction.AUDIT_TRAIL_READ, "AUDIT_TRAIL", null);
        return repository.findAll(filter(ctx.clinicId(), action, resourceId, from, to), pageable);
    }

    private static Specification<AuditEvent> filter(UUID clinicId, AuditAction action, UUID resourceId,
            Instant from, Instant to) {
        return (root, query, cb) -> {
            List<jakarta.persistence.criteria.Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("clinicId"), clinicId));
            if (action != null) {
                predicates.add(cb.equal(root.get("action"), action));
            }
            if (resourceId != null) {
                predicates.add(cb.equal(root.get("resourceId"), resourceId));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("occurredAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThan(root.get("occurredAt"), to));
            }
            return cb.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
    }
}
