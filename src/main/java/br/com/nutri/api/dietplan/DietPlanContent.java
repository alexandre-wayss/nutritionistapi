package br.com.nutri.api.dietplan;

import java.time.LocalTime;
import java.util.List;

/** Conteúdo completo de um plano, independente do banco. Usado para criar, substituir e copiar rascunhos. */
public record DietPlanContent(String title, String guidance, List<Meal> meals) {

    public record Meal(String name, LocalTime time, String notes, List<Item> items) {}

    public record Item(FoodPortion portion, List<FoodPortion> substitutions) {}
}
