package com.hanmadi.butler.domain.energy;

import java.math.BigDecimal;

import com.hanmadi.butler.domain.complex.Household;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** 세대 월별 사용량(가상 CSV에서 적재). */
@Entity
@Table(name = "energy_usage")
public class EnergyUsage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "household_id", nullable = false)
    private Household household;

    /** YYYY-MM */
    @Column(nullable = false, length = 7)
    private String month;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private EnergyType type;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal value;

    @Column(nullable = false, length = 10)
    private String unit;

    protected EnergyUsage() {
    }

    public EnergyUsage(Household household, String month, EnergyType type, BigDecimal value) {
        this.household = household;
        this.month = month;
        this.type = type;
        this.value = value;
        this.unit = type.unit();
    }

    public Long getId() { return id; }
    public Household getHousehold() { return household; }
    public String getMonth() { return month; }
    public EnergyType getType() { return type; }
    public BigDecimal getValue() { return value; }
    public String getUnit() { return unit; }
}
