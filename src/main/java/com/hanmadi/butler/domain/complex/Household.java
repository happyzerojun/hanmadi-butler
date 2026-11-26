package com.hanmadi.butler.domain.complex;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "household")
public class Household {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "complex_id", nullable = false)
    private Complex complex;

    @Column(nullable = false, length = 10)
    private String dong;

    @Column(nullable = false, length = 10)
    private String ho;

    @Column(name = "area_m2", nullable = false, precision = 6, scale = 2)
    private BigDecimal areaM2;

    /** 유사 면적대 평균(energy_peer_avg)과 잇는 키. 예: "84" */
    @Column(name = "area_band", nullable = false, length = 10)
    private String areaBand;

    protected Household() {
    }

    public Household(Complex complex, String dong, String ho, BigDecimal areaM2, String areaBand) {
        this.complex = complex;
        this.dong = dong;
        this.ho = ho;
        this.areaM2 = areaM2;
        this.areaBand = areaBand;
    }

    public Long getId() { return id; }
    public Complex getComplex() { return complex; }
    public String getDong() { return dong; }
    public String getHo() { return ho; }
    public BigDecimal getAreaM2() { return areaM2; }
    public String getAreaBand() { return areaBand; }
}
