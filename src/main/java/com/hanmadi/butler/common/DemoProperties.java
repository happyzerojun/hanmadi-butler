package com.hanmadi.butler.common;

import java.time.LocalDateTime;
import java.time.ZoneId;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 데모 기준 시각 설정(설계 D7). fixedClock=true면 모든 "오늘·이번 달·다음 주" 해석이 now 기준이다.
 */
@ConfigurationProperties(prefix = "app.demo")
public record DemoProperties(boolean fixedClock, LocalDateTime now, ZoneId zone) {

    public DemoProperties {
        if (zone == null) {
            zone = ZoneId.of("Asia/Seoul");
        }
        if (fixedClock && now == null) {
            throw new IllegalArgumentException("app.demo.fixed-clock=true면 app.demo.now가 필요하다");
        }
    }
}
