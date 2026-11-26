package com.hanmadi.butler.domain.energy;

public enum EnergyType {
    ELECTRICITY("전기", "kWh"),
    GAS("가스", "m3"),
    WATER("수도", "m3");

    private final String korean;
    private final String unit;

    EnergyType(String korean, String unit) {
        this.korean = korean;
        this.unit = unit;
    }

    public String korean() { return korean; }
    public String unit() { return unit; }
}
