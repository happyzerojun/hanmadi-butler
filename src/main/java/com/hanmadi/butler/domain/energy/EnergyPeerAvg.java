package com.hanmadi.butler.domain.energy;

import java.math.BigDecimal;

import com.hanmadi.butler.domain.complex.Complex;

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

/** 유사 면적대 월별 평균(가상 CSV의 peer_* 컬럼). */
@Entity
@Table(name = "energy_peer_avg")
public class EnergyPeerAvg {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "complex_id", nullable = false)
    private Complex complex;

    @Column(name = "area_band", nullable = false, length = 10)
    private String areaBand;

    @Column(nullable = false, length = 7)
    private String month;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private EnergyType type;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal value;

    @Column(nullable = false, length = 10)
    private String unit;

    protected EnergyPeerAvg() {
    }

    public EnergyPeerAvg(Complex complex, String areaBand, String month, EnergyType type, BigDecimal value) {
        this.complex = complex;
        this.areaBand = areaBand;
        this.month = month;
        this.type = type;
        this.value = value;
        this.unit = type.unit();
    }

    public Long getId() { return id; }
    public Complex getComplex() { return complex; }
    public String getAreaBand() { return areaBand; }
    public String getMonth() { return month; }
    public EnergyType getType() { return type; }
    public BigDecimal getValue() { return value; }
    public String getUnit() { return unit; }
}
