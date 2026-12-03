package br.com.nutri.api.measurement;

import java.math.BigDecimal;

/**
 * Tipos de medida e suas unidades fixas. A unidade é definida pelo servidor, nunca pelo cliente.
 * Os limites recusam erros de digitação evidentes (ex.: 7250 kg); não são limites clínicos.
 */
public enum MeasurementType {
    WEIGHT("kg", "0.5", "400"),
    HEIGHT("cm", "20", "250"),
    WAIST_CIRCUMFERENCE("cm", "5", "300"),
    HIP_CIRCUMFERENCE("cm", "5", "300"),
    ABDOMINAL_CIRCUMFERENCE("cm", "5", "300"),
    ARM_CIRCUMFERENCE("cm", "5", "300"),
    CALF_CIRCUMFERENCE("cm", "5", "300"),
    BODY_FAT_PERCENTAGE("%", "1", "80");

    private final String unit;
    private final BigDecimal min;
    private final BigDecimal max;

    MeasurementType(String unit, String min, String max) {
        this.unit = unit;
        this.min = new BigDecimal(min);
        this.max = new BigDecimal(max);
    }

    public String unit() {
        return unit;
    }

    public boolean accepts(BigDecimal value) {
        return value.compareTo(min) >= 0 && value.compareTo(max) <= 0;
    }

    public BigDecimal min() {
        return min;
    }

    public BigDecimal max() {
        return max;
    }
}
