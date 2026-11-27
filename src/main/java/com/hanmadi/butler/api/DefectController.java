package com.hanmadi.butler.api;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hanmadi.butler.domain.defect.DefectService;
import com.hanmadi.butler.domain.defect.DefectService.Card;

/** 하자보수 AS 접수 확인 카드의 승인·취소. 접수는 입주민이 버튼을 눌렀을 때만 일어난다. */
@RestController
@RequestMapping("/api/defects")
public class DefectController {

    private final DefectService defects;

    public DefectController(DefectService defects) {
        this.defects = defects;
    }

    @PostMapping("/{id}/confirm")
    public Card confirm(@RequestHeader(name = "X-Household-Id", defaultValue = "1") Long householdId,
                        @PathVariable Long id) {
        return defects.confirm(id, householdId);
    }

    @PostMapping("/{id}/cancel")
    public Card cancel(@RequestHeader(name = "X-Household-Id", defaultValue = "1") Long householdId,
                       @PathVariable Long id) {
        return defects.cancel(id, householdId);
    }
}
