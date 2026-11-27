package com.hanmadi.butler.api;

import java.time.LocalDate;
import java.time.LocalTime;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hanmadi.butler.domain.reservation.ReservationService;
import com.hanmadi.butler.domain.reservation.ReservationService.Card;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 예약 미리보기·확정·취소. 확정은 사용자가 확인 카드의 승인 버튼을 눌렀을 때만 이 API로 들어온다(NFR-04).
 */
@RestController
@RequestMapping("/api/reservations")
public class ReservationController {

    private final ReservationService reservations;

    public ReservationController(ReservationService reservations) {
        this.reservations = reservations;
    }

    public record PreviewRequest(@NotBlank String facility, @NotNull LocalDate date, @NotNull LocalTime start,
                                 @Min(1) int hours) {
    }

    @PostMapping("/preview")
    public Card preview(@RequestHeader(name = "X-Household-Id", defaultValue = "1") Long householdId,
                        @Valid @RequestBody PreviewRequest req) {
        return reservations.preview(householdId, req.facility(), req.date(), req.start(), req.hours());
    }

    @PostMapping("/{id}/confirm")
    public Card confirm(@RequestHeader(name = "X-Household-Id", defaultValue = "1") Long householdId,
                        @PathVariable Long id) {
        return reservations.confirm(id, householdId);
    }

    @PostMapping("/{id}/cancel")
    public Card cancel(@RequestHeader(name = "X-Household-Id", defaultValue = "1") Long householdId,
                       @PathVariable Long id) {
        return reservations.cancel(id, householdId);
    }
}
