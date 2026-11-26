package com.hanmadi.butler.common;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 현재 시각은 반드시 이 Clock으로만 얻는다. LocalDateTime.now() 직접 호출 금지. */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock(DemoProperties demo) {
        if (demo.fixedClock()) {
            return Clock.fixed(demo.now().atZone(demo.zone()).toInstant(), demo.zone());
        }
        return Clock.system(demo.zone());
    }
}
