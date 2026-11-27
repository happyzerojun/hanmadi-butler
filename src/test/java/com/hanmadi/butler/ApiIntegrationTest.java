package com.hanmadi.butler;

import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hanmadi.butler.demo.DemoResetService;

@SpringBootTest(properties = "app.seed.on-startup=never")
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class ApiIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired DemoResetService reset;
    @Autowired ObjectMapper om;

    @BeforeEach
    void setUp() {
        reset.reset();
    }

    @Test
    void 에너지_조회_API() throws Exception {
        mvc.perform(get("/api/energy/usage").param("month", "2026-11").param("type", "ELECTRICITY")
                        .header("X-Household-Id", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.value", is(340)))
                .andExpect(jsonPath("$.vsPrevMonthPct", is(42)))
                .andExpect(jsonPath("$.vsPeerPct", is(42)))
                .andExpect(jsonPath("$.series.length()", is(12)));
        mvc.perform(get("/api/energy/usage").param("month", "2026-12"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code", is("NO_DATA")));
    }

    @Test
    void 예약_6시간은_422와_대안() throws Exception {
        mvc.perform(post("/api/reservations/preview").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"facility\":\"독서실\",\"date\":\"2026-12-05\",\"start\":\"14:00\",\"hours\":6}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("RULE_VIOLATION")))
                .andExpect(jsonPath("$.rule", is("MAX_HOURS_PER_BOOKING")))
                .andExpect(jsonPath("$.alternatives[0].end", is("18:00:00")))
                .andExpect(jsonPath("$.alternatives[0].hours", is(4)));
    }

    @Test
    void 예약_미리보기_후_승인() throws Exception {
        String body = mvc.perform(post("/api/reservations/preview").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"facility\":\"독서실\",\"date\":\"2026-12-05\",\"start\":\"14:00\",\"hours\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("PREVIEW")))
                .andExpect(jsonPath("$.seatNote", is("빈 좌석 자동 배정")))
                .andReturn().getResponse().getContentAsString();
        long id = om.readTree(body).get("reservationId").asLong();
        mvc.perform(post("/api/reservations/" + id + "/confirm"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("CONFIRMED")))
                .andExpect(jsonPath("$.seatNo", is(1)));
    }

    @Test
    void 데모_기준_시각() throws Exception {
        mvc.perform(get("/api/demo/clock"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.now", is("2026-11-30T10:00")))
                .andExpect(jsonPath("$.virtualData", is(true)));
    }
}
