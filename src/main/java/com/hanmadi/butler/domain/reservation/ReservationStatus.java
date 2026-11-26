package com.hanmadi.butler.domain.reservation;

/** PREVIEW(확인 카드) → CONFIRMED(사용자 승인) 또는 CANCELED. 확정은 사람의 버튼 클릭으로만 일어난다. */
public enum ReservationStatus { PREVIEW, CONFIRMED, CANCELED }
