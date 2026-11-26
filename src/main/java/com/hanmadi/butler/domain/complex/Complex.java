package com.hanmadi.butler.domain.complex;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 가상 단지. 실제 단지 데이터는 쓰지 않는다(isVirtual 항상 true). */
@Entity
@Table(name = "complex")
public class Complex {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "household_count", nullable = false)
    private int householdCount;

    @Column(name = "is_virtual", nullable = false)
    private boolean virtual = true;

    protected Complex() {
    }

    public Complex(String name, int householdCount) {
        this.name = name;
        this.householdCount = householdCount;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public int getHouseholdCount() { return householdCount; }
    public boolean isVirtual() { return virtual; }
}
