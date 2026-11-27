package com.hanmadi.butler.api;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.hanmadi.butler.domain.energy.EnergyQueryService.NoDataException;
import com.hanmadi.butler.domain.reservation.ReservationException;
import com.hanmadi.butler.domain.reservation.ReservationException.Alternative;

/** 오류 응답 형식(설계 6장): { code, message, rule?, alternatives? } */
@RestControllerAdvice
public class ApiErrorHandler {

    public record ApiError(String code, String message, String rule, List<Alternative> alternatives) {
    }

    @ExceptionHandler(ReservationException.class)
    ResponseEntity<ApiError> reservation(ReservationException e) {
        return ResponseEntity.status(e.code().httpStatus).body(new ApiError(e.code().name(), e.getMessage(),
                e.rule() == null ? null : e.rule().name(), e.alternatives()));
    }

    @ExceptionHandler(NoDataException.class)
    ResponseEntity<ApiError> noData(NoDataException e) {
        return ResponseEntity.status(404).body(new ApiError("NO_DATA", e.getMessage(), null, List.of()));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, MethodArgumentTypeMismatchException.class,
            IllegalArgumentException.class})
    ResponseEntity<ApiError> badRequest(Exception e) {
        return ResponseEntity.badRequest().body(new ApiError("BAD_REQUEST", e.getMessage(), null, List.of()));
    }
}
