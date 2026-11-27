package com.hanmadi.butler.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import com.hanmadi.butler.core.assistant.AnswerComposer;
import com.hanmadi.butler.core.assistant.ChatService;
import com.hanmadi.butler.core.search.E5Embedder;

/**
 * 녹화 전 콜드 스타트 대비(레드팀 2단계). 앱이 뜬 직후 읽기 전용 경로(문서 검색·근거 판정·에너지 조회·답변 작성)를
 * 몇 번 미리 돌려 임베딩 모델과 JIT를 데운다. 예약·접수 미리보기는 부르지 않는다. 데모 초기화 경로는
 * 기동 때 시드를 다시 적재하는 설정(app.seed.on-startup=always)일 때만 한 번 더 돌린다(그때는 어차피 막 초기화된 상태다).
 * 서버 모드에서만 돈다(평가·테스트는 app.demo.warmup=false).
 */
@Component
@ConditionalOnProperty(name = "app.demo.warmup", havingValue = "true")
public class DemoWarmup {

    private static final Logger log = LoggerFactory.getLogger(DemoWarmup.class);
    private static final String[] QUESTIONS = {
            "주차장 도장 공사 언제야?", "다음 주에 엘리베이터 점검 있어?", "이번 달 전기 왜 많이 나왔어?", "비닐은 무슨 요일에 버려?"};

    private final ChatService chat;
    private final AnswerComposer composer;
    private final E5Embedder embedder;
    private final DemoResetService reset;
    private final com.hanmadi.butler.common.SeedProperties seed;

    public DemoWarmup(ChatService chat, AnswerComposer composer, E5Embedder embedder, DemoResetService reset,
                      com.hanmadi.butler.common.SeedProperties seed) {
        this.seed = seed;
        this.chat = chat;
        this.composer = composer;
        this.embedder = embedder;
        this.reset = reset;
    }

    @EventListener(ApplicationReadyEvent.class)
    @org.springframework.transaction.annotation.Transactional
    public void warmUp() {
        long t0 = System.nanoTime();
        try {
            for (int round = 0; round < 3; round++) {
                for (String q : QUESTIONS) {
                    composer.compose(q, chat.route(q, 1L));
                }
            }
            // 데모 초기화는 문서 문단을 다시 임베딩한다. 긴 문단 임베딩 경로를 데운다(데이터는 바꾸지 않음)
            if (embedder.available()) {
                String passage = String.join("\n", java.util.Collections.nCopies(12,
                        "- 운영 시간: 오전 6시 ~ 오후 11시, 좌석별 시간 예약, 1회 최대 4시간, 하루 최대 8시간"));
                for (int i = 0; i < 3; i++) {
                    embedder.embedPassages(java.util.List.of(passage, passage, passage, passage));
                }
            }
            // 데모 초기화 경로도 데운다. 기동 때 이미 초기화한 설정에서만(기존 데이터를 지우지 않게)
            if (seed.onStartup() == com.hanmadi.butler.common.SeedProperties.OnStartup.ALWAYS) {
                reset.reset();
            }
            log.info("녹화용 워밍업 완료: {}ms (임베딩 {})", (System.nanoTime() - t0) / 1_000_000,
                    embedder.available() ? "사용" : "없음");
        } catch (RuntimeException e) {
            log.warn("워밍업 중 오류(무시하고 계속): {}", e.getMessage());
        }
    }
}
