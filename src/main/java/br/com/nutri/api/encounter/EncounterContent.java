package br.com.nutri.api.encounter;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** Conteúdo clínico do atendimento. Nunca vai para logs nem para a auditoria. */
@Embeddable
public record EncounterContent(
        @Column(name = "anamnesis") String anamnesis,
        @Column(name = "goals") String goals,
        @Column(name = "habits") String habits,
        @Column(name = "restrictions_and_allergies") String restrictionsAndAllergies,
        @Column(name = "observations") String observations,
        @Column(name = "assessment") String assessment,
        @Column(name = "conduct") String conduct) {}
