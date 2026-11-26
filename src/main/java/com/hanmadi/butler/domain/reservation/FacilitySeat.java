package com.hanmadi.butler.domain.reservation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** 독서실 좌석(설계 D5, 가상 20석). 시간 겹침 금지는 좌석 단위로 DB가 막는다. */
@Entity
@Table(name = "facility_seat")
public class FacilitySeat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "facility_id", nullable = false)
    private Facility facility;

    @Column(name = "seat_no", nullable = false)
    private int seatNo;

    protected FacilitySeat() {
    }

    public FacilitySeat(Facility facility, int seatNo) {
        this.facility = facility;
        this.seatNo = seatNo;
    }

    public Long getId() { return id; }
    public Facility getFacility() { return facility; }
    public int getSeatNo() { return seatNo; }
}
