package com.hanmadi.butler;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import com.hanmadi.butler.core.llm.LlmGateway;
import com.hanmadi.butler.demo.DemoResetService;

/** 가로채기 시험 장면: 일부러 틀린 숫자를 넣은 모델 응답이 실제 AnswerComposer 경로에서 막히는가. */
@SpringBootTest(properties = "app.seed.on-startup=never")
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class GuardDemoIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired DemoResetService reset;
    @Autowired LlmGateway llm;

    @BeforeEach
    void setUp() {
        reset.reset();
    }

    @Test
    void 틀린_숫자_52퍼센트는_막히고_도구_값_42퍼센트로_답한다() throws Exception {
        var modeBefore = llm.mode();
        mvc.perform(post("/api/demo/guard-test").header("X-Household-Id", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.draft", is("전월보다 52% 늘었어요. 겨울철 전열 기구 사용이 원인일 수 있어요.")))
                .andExpect(jsonPath("$.source", is("TEMPLATE")))
                .andExpect(jsonPath("$.numberCheck.passed", is(false)))
                .andExpect(jsonPath("$.numberCheck.mismatches", contains("52%")))
                .andExpect(jsonPath("$.numberCheck.matches[0].token", is("52%")))
                .andExpect(jsonPath("$.numberCheck.matches[0].ok", is(false)))
                .andExpect(jsonPath("$.finalAnswer", containsString("42%")))
                .andExpect(jsonPath("$.finalCheck.passed", is(true)))
                .andExpect(jsonPath("$.guardNote", containsString("52%")))
                .andExpect(jsonPath("$.note", containsString("시험")));
        // 운영 LLM 설정은 그대로다
        org.assertj.core.api.Assertions.assertThat(llm.mode()).isEqualTo(modeBefore);
    }

    @Nested
    @SpringBootTest(properties = {"app.seed.on-startup=never", "app.demo.enabled=false"})
    @AutoConfigureMockMvc
    @Import(TestcontainersConfig.class)
    class 비활성 {

        @Autowired MockMvc mvc2;

        @Test
        void 데모가_꺼져_있으면_404() throws Exception {
            mvc2.perform(post("/api/demo/guard-test")).andExpect(status().isNotFound());
        }
    }
}
