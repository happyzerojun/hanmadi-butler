package com.hanmadi.butler.api;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hanmadi.butler.demo.GuardDemoService;
import com.hanmadi.butler.demo.GuardDemoService.GuardTest;

/** 가로채기 시험 장면 API. app.demo.enabled=true일 때만 있다(아니면 404). */
@RestController
@RequestMapping("/api/demo")
@ConditionalOnProperty(name = "app.demo.enabled", havingValue = "true")
public class GuardDemoController {

    private final GuardDemoService service;

    public GuardDemoController(GuardDemoService service) {
        this.service = service;
    }

    @PostMapping("/guard-test")
    public GuardTest guardTest(@RequestHeader(value = "X-Household-Id", defaultValue = "1") Long householdId) {
        return service.run(householdId);
    }
}
