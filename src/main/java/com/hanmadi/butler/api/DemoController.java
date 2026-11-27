package com.hanmadi.butler.api;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hanmadi.butler.common.DemoProperties;
import com.hanmadi.butler.demo.DemoResetService;
import com.hanmadi.butler.demo.DemoResetService.Summary;

/** 데모 초기화(FR-12)와 데모 기준 시각 조회(화면 상단 표시용). */
@RestController
@RequestMapping("/api/demo")
public class DemoController {

    private final DemoResetService reset;
    private final Clock clock;
    private final DemoProperties demo;

    public DemoController(DemoResetService reset, Clock clock, DemoProperties demo) {
        this.reset = reset;
        this.clock = clock;
        this.demo = demo;
    }

    @PostMapping("/reset")
    public Summary reset() {
        return reset.reset();
    }

    @GetMapping("/clock")
    public Map<String, Object> clock() {
        return Map.of("now", LocalDateTime.now(clock).toString(), "fixed", demo.fixedClock(),
                "zone", demo.zone().getId(), "virtualData", true);
    }
}
