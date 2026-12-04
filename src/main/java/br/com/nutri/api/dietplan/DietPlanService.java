package br.com.nutri.api.dietplan;

import br.com.nutri.api.audit.AuditAction;
import br.com.nutri.api.audit.AuditService;
import br.com.nutri.api.catalog.Nutrient;
import br.com.nutri.api.catalog.NutrientRepository;
import br.com.nutri.api.identity.ClinicContext;
import br.com.nutri.api.patient.PatientAccess;
import br.com.nutri.api.shared.error.ApiException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Planos alimentares (RF-05) e suas versões publicadas (RF-06).
 *
 * <p>Publicação: tudo acontece numa única transação. A linha do paciente é travada (SELECT ... FOR UPDATE),
 * então duas publicações para o mesmo paciente acontecem uma depois da outra. O banco ainda garante,
 * com índices únicos, no máximo uma versão vigente e números de versão sem repetição. Se qualquer passo
 * falhar, a transação inteira é desfeita e nada fica publicado pela metade.
 */
@Service
public class DietPlanService {

    private static final String RESOURCE = "DIET_PLAN";

    private final DietPlanRepository plans;
    private final PatientAccess patientAccess;
    private final AuditService audit;
    private final PlanNutritionCalculator nutrition;
    private final NutrientRepository nutrientCatalog;

    public DietPlanService(DietPlanRepository plans, PatientAccess patientAccess, AuditService audit,
            PlanNutritionCalculator nutrition, NutrientRepository nutrientCatalog) {
        this.plans = plans;
        this.patientAccess = patientAccess;
        this.audit = audit;
        this.nutrition = nutrition;
        this.nutrientCatalog = nutrientCatalog;
    }

    /**
     * Plano com conteúdo já carregado. Montado dentro da transação, porque refeições e itens são carregados sob
     * demanda e não podem ser lidos depois que ela termina.
     */
    public record DietPlanView(DietPlan plan, DietPlanContent content, Map<String, Nutrient> nutrients) {}

    /** Plano com conteúdo e nomes dos nutrientes (na ordem do catálogo), dentro da transação. */
    private DietPlanView view(DietPlan plan) {
        Map<String, Nutrient> byCode = new LinkedHashMap<>();
        nutrientCatalog.findAllByOrderByPositionAsc().forEach(n -> byCode.put(n.getCode(), n));
        return new DietPlanView(plan, plan.toContent(), byCode);
    }

    @Transactional
    public DietPlanView createDraft(ClinicContext ctx, UUID patientId, DietPlanContent content) {
        patientAccess.requireActive(ctx, patientId);
        DietPlan plan = plans.save(new DietPlan(ctx.clinicId(), patientId, ctx.userId(), null,
                nutrition.apply(ctx.clinicId(), content, false)));
        audit.recordSuccess(ctx, AuditAction.DIET_PLAN_CREATED, RESOURCE, plan.getId());
        return view(plan);
    }

    /** Nova revisão: rascunho copiado de uma versão publicada, para ajustar no retorno do paciente. */
    @Transactional
    public DietPlanView createRevision(ClinicContext ctx, UUID patientId, UUID publishedPlanId) {
        patientAccess.requireActive(ctx, patientId);
        DietPlan source = find(ctx, patientId, publishedPlanId);
        if (source.isDraft()) {
            throw ApiException.conflict("diet-plan-not-published",
                    "Só é possível criar uma revisão a partir de uma versão publicada.");
        }
        DietPlan draft = plans.save(
                new DietPlan(ctx.clinicId(), patientId, ctx.userId(), source.getId(),
                        nutrition.apply(ctx.clinicId(), source.toContent(), true)));
        audit.recordSuccess(ctx, AuditAction.DIET_PLAN_REVISION_CREATED, RESOURCE, draft.getId());
        return view(draft);
    }

    @Transactional
    public DietPlanView updateDraft(ClinicContext ctx, UUID patientId, UUID planId, long expectedVersion,
            DietPlanContent content) {
        DietPlan plan = findDraft(ctx, patientId, planId, expectedVersion);
        plans.deleteMealsOf(plan.getId());
        plan.replaceContent(nutrition.apply(ctx.clinicId(), content, false));
        // A entidade já é gerenciada nesta transação: basta gravar (flush). Um save() faria merge, que tentaria
        // buscar no banco as refeições novas ainda não gravadas.
        plans.flush();
        audit.recordSuccess(ctx, AuditAction.DIET_PLAN_UPDATED, RESOURCE, plan.getId());
        return view(plan);
    }

    @Transactional
    public void deleteDraft(ClinicContext ctx, UUID patientId, UUID planId) {
        DietPlan plan = find(ctx, patientId, planId);
        ensureDraft(plan);
        plans.delete(plan);
        audit.recordSuccess(ctx, AuditAction.DIET_PLAN_DELETED, RESOURCE, plan.getId());
    }

    @Transactional
    public DietPlanView publish(ClinicContext ctx, UUID patientId, UUID planId, long expectedVersion) {
        // 1. Trava o paciente: publicações concorrentes do mesmo paciente esperam aqui, em fila.
        patientAccess.lockActive(ctx, patientId);
        // 2. Só depois lê o rascunho, já vendo o que a publicação anterior gravou.
        DietPlan draft = findDraft(ctx, patientId, planId, expectedVersion);
        if (!draft.isPublishable()) {
            throw ApiException.conflict("diet-plan-incomplete",
                    "Para publicar, o plano precisa de ao menos uma refeição com itens.");
        }
        // 3. A versão vigente anterior deixa de ser vigente (continua consultável no histórico).
        plans.findByClinicIdAndPatientIdAndCurrentTrue(ctx.clinicId(), patientId).ifPresent(previous -> {
            previous.supersede();
            plans.flush(); // grava antes de marcar a nova, respeitando o índice "uma vigente por paciente"
        });
        // 4. Numera e publica.
        int nextNumber = plans.findMaxVersionNumber(ctx.clinicId(), patientId) + 1;
        draft.publish(nextNumber, ctx.userId());
        plans.flush();
        audit.recordSuccess(ctx, AuditAction.DIET_PLAN_PUBLISHED, RESOURCE, draft.getId());
        return view(draft);
    }

    @Transactional
    public DietPlanView get(ClinicContext ctx, UUID patientId, UUID planId) {
        DietPlan plan = find(ctx, patientId, planId);
        audit.recordSuccess(ctx, AuditAction.DIET_PLAN_READ, RESOURCE, plan.getId());
        return view(plan);
    }

    @Transactional
    public DietPlanView getCurrent(ClinicContext ctx, UUID patientId) {
        patientAccess.require(ctx, patientId);
        DietPlan plan = plans.findByClinicIdAndPatientIdAndCurrentTrue(ctx.clinicId(), patientId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "no-current-diet-plan",
                        "Recurso não encontrado", "O paciente ainda não tem plano publicado."));
        audit.recordSuccess(ctx, AuditAction.DIET_PLAN_READ, RESOURCE, plan.getId());
        return view(plan);
    }

    @Transactional
    public Page<DietPlan> list(ClinicContext ctx, UUID patientId, DietPlanStatus status, Pageable pageable) {
        patientAccess.require(ctx, patientId);
        audit.recordSuccess(ctx, AuditAction.DIET_PLAN_LISTED, "PATIENT", patientId);
        return status == null
                ? plans.findByClinicIdAndPatientId(ctx.clinicId(), patientId, pageable)
                : plans.findByClinicIdAndPatientIdAndStatus(ctx.clinicId(), patientId, status, pageable);
    }

    private DietPlan find(ClinicContext ctx, UUID patientId, UUID planId) {
        patientAccess.require(ctx, patientId);
        return plans.findByIdAndClinicIdAndPatientId(planId, ctx.clinicId(), patientId)
                .orElseThrow(() -> ApiException.notFound("Plano alimentar"));
    }

    private DietPlan findDraft(ClinicContext ctx, UUID patientId, UUID planId, long expectedVersion) {
        DietPlan plan = find(ctx, patientId, planId);
        ensureDraft(plan);
        if (!Objects.equals(plan.getVersion(), expectedVersion)) {
            throw ApiException.staleVersion();
        }
        return plan;
    }

    private static void ensureDraft(DietPlan plan) {
        if (!plan.isDraft()) {
            throw ApiException.conflict("diet-plan-published",
                    "Versões publicadas são imutáveis. Crie uma revisão para alterar o plano.");
        }
    }
}
