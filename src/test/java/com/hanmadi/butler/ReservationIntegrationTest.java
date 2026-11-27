package com.hanmadi.butler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionTemplate;

import com.hanmadi.butler.demo.DemoResetService;
import com.hanmadi.butler.domain.complex.ComplexRepository;
import com.hanmadi.butler.domain.complex.Household;
import com.hanmadi.butler.domain.complex.HouseholdRepository;
import com.hanmadi.butler.domain.reservation.FacilityRepository;
import com.hanmadi.butler.domain.reservation.FacilitySeatRepository;
import com.hanmadi.butler.domain.reservation.Reservation;
import com.hanmadi.butler.domain.reservation.ReservationException;
import com.hanmadi.butler.domain.reservation.ReservationException.Code;
import com.hanmadi.butler.domain.reservation.ReservationException.Rule;
import com.hanmadi.butler.domain.reservation.ReservationRepository;
import com.hanmadi.butler.domain.reservation.ReservationService;
import com.hanmadi.butler.domain.reservation.ReservationService.Card;
import com.hanmadi.butler.domain.reservation.ReservationStatus;

/**
 * 예약 규칙과 동시성(설계 7.3). 데모 기준 시각 2026-11-30(월) 10:00, 이번 주 토요일 = 12/5.
 */
@SpringBootTest(properties = "app.seed.on-startup=never")
@Import(TestcontainersConfig.class)
class ReservationIntegrationTest {

    static final Long H = 1L;
    static final LocalDate SAT = LocalDate.of(2026, 12, 5);
    static final LocalTime T14 = LocalTime.of(14, 0);

    @Autowired DemoResetService reset;
    @Autowired ReservationService service;
    @Autowired ReservationRepository reservations;
    @Autowired HouseholdRepository households;
    @Autowired ComplexRepository complexes;
    @Autowired FacilityRepository facilities;
    @Autowired FacilitySeatRepository seats;
    @Autowired TransactionTemplate tx;

    @BeforeEach
    void setUp() {
        reset.reset();
    }

    @Test
    void 장면C_토요일_14시_3시간_미리보기는_확정을_만들지_않는다() {
        Card card = service.preview(H, "독서실", SAT, T14, 3);
        assertThat(card.status()).isEqualTo(ReservationStatus.PREVIEW);
        assertThat(card.end()).isEqualTo(LocalTime.of(17, 0));
        assertThat(card.seatNote()).isEqualTo("빈 좌석 자동 배정");
        assertThat(reservations.countByStatus(ReservationStatus.CONFIRMED)).isZero();
    }

    @Test
    void 승인하면_확정되고_좌석이_배정된다() {
        Card card = service.preview(H, "독서실", SAT, T14, 3);
        Card confirmed = service.confirm(card.reservationId(), H);
        assertThat(confirmed.status()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(confirmed.seatNo()).isEqualTo(1);
        assertThat(confirmed.seatNote()).isEqualTo("좌석 1번");
    }

    @Test
    void 장면C_6시간_요청은_거절되고_4시간_대안이_나온다() {
        assertThatThrownBy(() -> service.preview(H, "독서실", SAT, T14, 6))
                .isInstanceOfSatisfying(ReservationException.class, e -> {
                    assertThat(e.code()).isEqualTo(Code.RULE_VIOLATION);
                    assertThat(e.rule()).isEqualTo(Rule.MAX_HOURS_PER_BOOKING);
                    assertThat(e.alternatives()).singleElement().satisfies(a -> {
                        assertThat(a.start()).isEqualTo(T14);
                        assertThat(a.end()).isEqualTo(LocalTime.of(18, 0));
                        assertThat(a.hours()).isEqualTo(4);
                    });
                });
    }

    @Test
    void 이용일_14일_전부터만_예약된다() {
        service.preview(H, "독서실", LocalDate.of(2026, 12, 14), T14, 2); // 14일 뒤: 가능
        assertThatThrownBy(() -> service.preview(H, "독서실", LocalDate.of(2026, 12, 15), T14, 2))
                .isInstanceOfSatisfying(ReservationException.class,
                        e -> assertThat(e.rule()).isEqualTo(Rule.ADVANCE_DAYS));
    }

    @Test
    void 운영_시간을_넘으면_거절되고_마감까지의_대안이_나온다() {
        assertThatThrownBy(() -> service.preview(H, "독서실", SAT, LocalTime.of(22, 0), 3))
                .isInstanceOfSatisfying(ReservationException.class, e -> {
                    assertThat(e.rule()).isEqualTo(Rule.OPERATING_HOURS);
                    assertThat(e.alternatives()).singleElement()
                            .satisfies(a -> assertThat(a.end()).isEqualTo(LocalTime.of(23, 0)));
                });
    }

    @Test
    void 지난_시간은_예약할_수_없다() {
        assertThatThrownBy(() -> service.preview(H, "독서실", LocalDate.of(2026, 11, 30), LocalTime.of(9, 0), 1))
                .isInstanceOfSatisfying(ReservationException.class,
                        e -> assertThat(e.rule()).isEqualTo(Rule.PAST_TIME));
    }

    @Test
    void 하루_8시간을_넘기면_거절된다() {
        service.confirm(service.preview(H, "독서실", SAT, LocalTime.of(8, 0), 4).reservationId(), H);
        service.confirm(service.preview(H, "독서실", SAT, LocalTime.of(12, 0), 4).reservationId(), H);
        assertThatThrownBy(() -> service.preview(H, "독서실", SAT, LocalTime.of(18, 0), 1))
                .isInstanceOfSatisfying(ReservationException.class, e -> {
                    assertThat(e.rule()).isEqualTo(Rule.MAX_HOURS_PER_DAY);
                    assertThat(e.alternatives()).isEmpty();
                });
    }

    @Test
    void 예약이_없는_피트니스는_안내만_한다() {
        assertThatThrownBy(() -> service.preview(H, "피트니스", SAT, T14, 1))
                .isInstanceOfSatisfying(ReservationException.class, e -> {
                    assertThat(e.rule()).isEqualTo(Rule.NOT_RESERVABLE);
                    assertThat(e.getMessage()).contains("예약 없이");
                });
    }

    @Test
    void 같은_세대가_겹치는_시간을_두_번_확정할_수_없다() {
        Card a = service.preview(H, "독서실", SAT, T14, 3);
        Card b = service.preview(H, "독서실", SAT, LocalTime.of(15, 0), 2); // a 확정 전이라 미리보기는 된다
        service.confirm(a.reservationId(), H);
        assertThatThrownBy(() -> service.confirm(b.reservationId(), H))
                .isInstanceOfSatisfying(ReservationException.class,
                        e -> assertThat(e.code()).isEqualTo(Code.HOUSEHOLD_OVERLAP));
        assertThatThrownBy(() -> service.preview(H, "독서실", SAT, LocalTime.of(16, 0), 1))
                .isInstanceOfSatisfying(ReservationException.class,
                        e -> assertThat(e.code()).isEqualTo(Code.HOUSEHOLD_OVERLAP));
    }

    @Test
    void 같은_승인을_동시에_두_번_눌러도_확정은_한_건이다() throws Exception {
        Card card = service.preview(H, "독서실", SAT, T14, 3);
        List<Card> results = runConcurrently(List.of(
                () -> service.confirm(card.reservationId(), H),
                () -> service.confirm(card.reservationId(), H)));
        assertThat(results).allSatisfy(c -> assertThat(c.status()).isEqualTo(ReservationStatus.CONFIRMED));
        assertThat(results.get(0).seatNo()).isEqualTo(results.get(1).seatNo());
        assertThat(reservations.countByStatus(ReservationStatus.CONFIRMED)).isEqualTo(1);
    }

    @Test
    void 마지막_좌석을_두_세대가_동시에_잡으면_한_세대만_성공한다() throws Exception {
        // 19석을 다른 세대들이 먼저 채운다
        List<Long> others = new ArrayList<>();
        tx.executeWithoutResult(s -> {
            var complex = complexes.findAll().get(0);
            for (int i = 1; i <= 21; i++) {
                others.add(households.save(new Household(complex, "102", String.valueOf(100 + i),
                        new BigDecimal("84.00"), "84")).getId());
            }
        });
        for (int i = 0; i < 19; i++) {
            Long h = others.get(i);
            service.confirm(service.preview(h, "독서실", SAT, T14, 2).reservationId(), h);
        }
        Long hA = others.get(19);
        Long hB = others.get(20);
        Card a = service.preview(hA, "독서실", SAT, T14, 2);
        Card b = service.preview(hB, "독서실", SAT, T14, 2);

        List<Object> outcomes = runConcurrentlyCatching(List.of(
                () -> service.confirm(a.reservationId(), hA),
                () -> service.confirm(b.reservationId(), hB)));

        long ok = outcomes.stream().filter(o -> o instanceof Card).count();
        assertThat(ok).isEqualTo(1);
        assertThat(outcomes).anySatisfy(o -> assertThat(o).isInstanceOfSatisfying(ReservationException.class,
                e -> assertThat(e.code()).isEqualTo(Code.SLOT_CONFLICT)));
        assertThat(reservations.countByStatus(ReservationStatus.CONFIRMED)).isEqualTo(20);
    }

    @Test
    void 유효_시간이_지난_카드는_확정할_수_없다() {
        Long id = tx.execute(s -> {
            var f = facilities.findByName("독서실").orElseThrow();
            var h = households.findById(H).orElseThrow();
            LocalDateTime now = LocalDateTime.of(2026, 11, 30, 10, 0);
            return reservations.save(Reservation.preview(f, h, SAT.atTime(T14), SAT.atTime(T14).plusHours(2),
                    now.minusMinutes(10), now.minusMinutes(5))).getId();
        });
        assertThatThrownBy(() -> service.confirm(id, H))
                .isInstanceOfSatisfying(ReservationException.class,
                        e -> assertThat(e.code()).isEqualTo(Code.PREVIEW_EXPIRED));
        assertThat(reservations.findById(id).orElseThrow().getStatus()).isEqualTo(ReservationStatus.CANCELED);
    }

    @Test
    void 다른_세대의_예약은_확정할_수_없다() {
        Card card = service.preview(H, "독서실", SAT, T14, 2);
        assertThatThrownBy(() -> service.confirm(card.reservationId(), 999L))
                .isInstanceOfSatisfying(ReservationException.class,
                        e -> assertThat(e.code()).isEqualTo(Code.NOT_FOUND));
    }

    @Test
    void 카드_취소는_미리보기를_취소한다() {
        Card card = service.preview(H, "독서실", SAT, T14, 2);
        assertThat(service.cancel(card.reservationId(), H).status()).isEqualTo(ReservationStatus.CANCELED);
        assertThatThrownBy(() -> service.confirm(card.reservationId(), H))
                .isInstanceOfSatisfying(ReservationException.class,
                        e -> assertThat(e.code()).isEqualTo(Code.INVALID_STATE));
    }

    private <T> List<T> runConcurrently(List<Callable<T>> tasks) throws Exception {
        List<Object> out = runConcurrentlyCatching(new ArrayList<>(tasks));
        List<T> results = new ArrayList<>();
        for (Object o : out) {
            if (o instanceof Exception e) {
                throw e;
            }
            @SuppressWarnings("unchecked") T t = (T) o;
            results.add(t);
        }
        return results;
    }

    private List<Object> runConcurrentlyCatching(List<? extends Callable<?>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<Object>> futures = new ArrayList<>();
            for (Callable<?> t : tasks) {
                futures.add(pool.submit(() -> {
                    go.await();
                    try {
                        return t.call();
                    } catch (Exception e) {
                        return e;
                    }
                }));
            }
            go.countDown();
            List<Object> out = new ArrayList<>();
            for (Future<Object> f : futures) {
                out.add(f.get());
            }
            return out;
        } finally {
            pool.shutdownNow();
        }
    }
}
