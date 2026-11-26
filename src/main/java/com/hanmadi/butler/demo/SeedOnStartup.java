package com.hanmadi.butler.demo;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import com.hanmadi.butler.common.SeedProperties;

/** 기동 시 시드 적재. 기본값 IF_EMPTY: 단지가 없을 때만 적재한다. */
@Component
public class SeedOnStartup implements ApplicationRunner {

    private final SeedProperties seed;
    private final DemoResetService reset;

    public SeedOnStartup(SeedProperties seed, DemoResetService reset) {
        this.seed = seed;
        this.reset = reset;
    }

    @Override
    public void run(ApplicationArguments args) {
        switch (seed.onStartup()) {
            case ALWAYS -> reset.reset();
            case IF_EMPTY -> {
                if (reset.isEmpty()) {
                    reset.reset();
                }
            }
            case NEVER -> {
            }
        }
    }
}
