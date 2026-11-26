package com.hanmadi.butler;

import java.util.TimeZone;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ButlerApplication {

    public static void main(String[] args) {
        // OS 시간대와 무관하게 같은 결과를 내기 위해 고정한다(설계 2장).
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Seoul"));
        SpringApplication.run(ButlerApplication.class, args);
    }
}
