package br.com.nutri.api.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/** Nutriente acompanhado pelo catálogo. Dado de referência, carregado pela migração. */
@Entity
@Immutable
@Table(name = "nutrient")
public class Nutrient {

    @Id
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String unit;

    @Column(nullable = false)
    private int position;

    protected Nutrient() {}

    public String getCode() { return code; }

    public String getName() { return name; }

    public String getUnit() { return unit; }

    public int getPosition() { return position; }
}
