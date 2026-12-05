package com.hanmadi.butler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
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
import com.hanmadi.butler.domain.reservation.ReservationRepository;
import com.hanmadi.butler.domain.reservation.ReservationService;
import com.hanmadi.butler.domain.reservation.ReservationService.Card;
import com.hanmadi.butler.domain.reservation.ReservationStatus;

/**
 * 동시성 부하 시험. 좌석 20석 독서실에 세대 50곳이 같은 시간을 동시에 확정한다.
 * 1) 서비스 경로: 시설 행 비관적 잠금으로 줄을 세워 정확히 20건만 성공, 좌석 중복 0
 * 2) 서비스를 건너뛴 경로: 애플리케이션 버그를 흉내 내 같은 좌석을 직접 확정 → DB EXCLUDE 제약이 막는다
 */
@SpringBootTest(properties = "app.seed.on-startup=never")
@Import(TestcontainersConfig.class)
class ReservationConcurrencyTest {

    static final LocalDate SAT = LocalDate.of(2026, 12, 5);
    static final LocalTime T14 = LocalTime.of(14, 0);
    static final int SEATS = 20;
    static final int HOUSEHOLDS = 50;

    @Autowired DemoResetService reset;
    @Autowired ReservationService service;
    @Autowired ReservationRepository reservations;
    @Autowired HouseholdRepository households;
    @Autowired ComplexRepository complexes;
    @Autowired FacilityRepository facilities;
    @Autowired FacilitySeatRepository seats;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        reset.reset();
    }

    @Test
    void 세대_50곳이_좌석_20석을_동시에_확정하면_정확히_20건만_성공하고_좌석은_겹치지_않는다() throws Exception {
        List<Long> hs = newHouseholds(HOUSEHOLDS);
        List<Card> previews = new ArrayList<>();
        for (Long h : hs) {
            previews.add(service.preview(h, "독서실", SAT, T14, 2)); // 미리보기는 확정이 아니므로 모두 통과
        }

        long t0 = System.nanoTime();
        List<Object> outcomes = runConcurrently(HOUSEHOLDS,
                i -> service.confirm(previews.get(i).reservationId(), hs.get(i)));
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000;

        List<Card> ok = outcomes.stream().filter(Card.class::isInstance).map(Card.class::cast).toList();
        Map<Code, Long> failures = outcomes.stream().filter(ReservationException.class::isInstance)
                .map(o -> ((ReservationException) o).code())
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
        System.out.printf("[concurrency] %d건 동시 확정: 성공 %d, 실패 %s, %dms%n",
                HOUSEHOLDS, ok.size(), failures, elapsedMs);

        assertThat(outcomes).noneMatch(o -> o instanceof Exception && !(o instanceof ReservationException));
        assertThat(ok).hasSize(SEATS);
        assertThat(ok).extracting(Card::seatNo).doesNotHaveDuplicates();
        assertThat(failures).containsOnlyKeys(Code.SLOT_CONFLICT).containsEntry(Code.SLOT_CONFLICT, (long) HOUSEHOLDS - SEATS);
        assertThat(reservations.countByStatus(ReservationStatus.CONFIRMED)).isEqualTo(SEATS);
        Integer overlaps = jdbc.queryForObject("""
                SELECT count(*) FROM reservation a JOIN reservation b
                  ON a.seat_id = b.seat_id AND a.id < b.id AND a.period && b.period
                WHERE a.status = 'CONFIRMED' AND b.status = 'CONFIRMED'
                """, Integer.class);
        assertThat(overlaps).isZero();
    }

    @Test
    void 서비스_잠금을_건너뛰고_같은_좌석을_확정해도_DB_EXCLUDE_제약이_막는다() {
        List<Long> hs = newHouseholds(2);
        LocalDateTime now = LocalDateTime.of(2026, 11, 30, 10, 0);
        tx.executeWithoutResult(s -> {
            var f = facilities.findByName("독서실").orElseThrow();
            var seat = seats.findByFacilityOrderBySeatNo(f).get(0);
            Reservation a = Reservation.preview(f, households.findById(hs.get(0)).orElseThrow(),
                    SAT.atTime(T14), SAT.atTime(T14).plusHours(2), now, now.plusMinutes(5));
            a.confirm(seat, now);
            reservations.saveAndFlush(a);
        });
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> {
            var f = facilities.findByName("독서실").orElseThrow();
            var seat = seats.findByFacilityOrderBySeatNo(f).get(0);
            // 14:00~16:00과 15:00~17:00은 한 시간 겹친다
            Reservation b = Reservation.preview(f, households.findById(hs.get(1)).orElseThrow(),
                    SAT.atTime(T14).plusHours(1), SAT.atTime(T14).plusHours(3), now, now.plusMinutes(5));
            b.confirm(seat, now);
            reservations.saveAndFlush(b);
        })).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ex_seat_overlap");
        assertThat(reservations.countByStatus(ReservationStatus.CONFIRMED)).isEqualTo(1);
    }

    private List<Long> newHouseholds(int n) {
        List<Long> ids = new ArrayList<>();
        tx.executeWithoutResult(s -> {
            var complex = complexes.findAll().get(0);
            for (int i = 1; i <= n; i++) {
                ids.add(households.save(new Household(complex, "103", String.valueOf(1000 + i),
                        new BigDecimal("84.00"), "84")).getId());
            }
        });
        return ids;
    }

    private List<Object> runConcurrently(int n, Function<Integer, Object> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<Object>> futures = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                int idx = i;
                futures.add(pool.submit(() -> {
                    go.await();
                    try {
                        return task.apply(idx);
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
