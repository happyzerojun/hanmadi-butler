package com.hanmadi.butler.domain.defect;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hanmadi.butler.core.ingest.DocChunk;
import com.hanmadi.butler.core.ingest.DocChunkRepository;
import com.hanmadi.butler.core.ingest.DocRepository;
import com.hanmadi.butler.domain.complex.Household;
import com.hanmadi.butler.domain.complex.HouseholdRepository;
import com.hanmadi.butler.domain.reservation.ReservationException;
import com.hanmadi.butler.domain.reservation.ReservationException.Code;

import jakarta.persistence.EntityManager;

/**
 * 하자보수 AS 접수(선택 기능 5). 접수 규칙은 코드에 박지 않고 10번 문서에서 읽는다:
 * "영업일 기준 N일 이내" 연락 기한, "도배 2년, 방수 5년…" 하자담보 기간, 긴급 연락처 문장.
 * 접수 확정은 입주민이 확인 카드에서 승인할 때만(예약과 같은 구조, NFR-04).
 */
@Service
public class DefectService {

    static final String DOC_NO = "10";
    static final long COMPLEX_ID = 1L;
    private static final Pattern BUSINESS_DAYS = Pattern.compile("영업일\\s*기준\\s*(\\d+)\\s*일");
    private static final Pattern WARRANTY = Pattern.compile("([가-힣]+(?:\\s[가-힣]+)?)\\s(\\d+)년");

    private final Clock clock;
    private final HouseholdRepository households;
    private final DefectReportRepository reports;
    private final DocRepository docs;
    private final DocChunkRepository chunks;
    private final EntityManager em;

    public DefectService(Clock clock, HouseholdRepository households, DefectReportRepository reports,
                         DocRepository docs, DocChunkRepository chunks, EntityManager em) {
        this.clock = clock;
        this.households = households;
        this.reports = reports;
        this.docs = docs;
        this.chunks = chunks;
        this.em = em;
    }

    /** 확인 카드. warranty는 문서에 그 종류의 기간이 있을 때만 채운다. */
    public record Card(Long reportId, String category, String location, String description, boolean urgent,
                       LocalDate contactBy, int businessDays, String warranty, String emergencyLine,
                       DefectReport.Status status, String receiptNo, LocalDateTime expiresAt) {

        static Card of(DefectReport d, int days, String warranty, String emergency) {
            return new Card(d.getId(), d.getCategory(), d.getLocation(), d.getDescription(), d.isUrgent(),
                    d.getContactBy(), days, warranty, emergency, d.getStatus(), d.getReceiptNo(), d.getExpiresAt());
        }
    }

    /** 10번 문서 청크(근거 표시용). */
    @Transactional(readOnly = true)
    public Optional<DocChunk> policyChunk() {
        return docs.findByComplexIdAndDocNo(COMPLEX_ID, DOC_NO)
                .flatMap(d -> chunks.findByDocOrderByOrdinal(d).stream().findFirst());
    }

    @Transactional
    public Card preview(Long householdId, String category, String location, String description, boolean urgent) {
        LocalDateTime now = LocalDateTime.now(clock);
        Household h = households.findById(householdId)
                .orElseThrow(() -> ReservationException.of(Code.NOT_FOUND, "세대를 찾지 못했어요."));
        String policy = policyChunk().map(DocChunk::getText)
                .orElseThrow(() -> ReservationException.of(Code.NOT_FOUND, "하자보수 안내 문서가 없어요."));
        int days = businessDays(policy);
        LocalDate contactBy = addBusinessDays(now.toLocalDate(), days);
        DefectReport d = reports.save(DefectReport.preview(h, category, location, description, urgent, contactBy,
                now, now.plusMinutes(10)));
        return Card.of(d, days, warranty(policy, category), emergencyLine(policy));
    }

    @Transactional(noRollbackFor = ReservationException.class)
    public Card confirm(Long reportId, Long householdId) {
        LocalDateTime now = LocalDateTime.now(clock);
        DefectReport d = reports.findByIdForUpdate(reportId)
                .filter(r -> r.getHousehold().getId().equals(householdId))
                .orElseThrow(() -> ReservationException.of(Code.NOT_FOUND, "접수 요청을 찾지 못했어요."));
        String policy = policyChunk().map(DocChunk::getText).orElse("");
        if (d.getStatus() == DefectReport.Status.PREVIEW) {
            if (d.isExpired(now)) {
                d.cancel();
                throw ReservationException.of(Code.PREVIEW_EXPIRED, "확인 카드 유효 시간이 지났어요. 다시 요청해 주세요.");
            }
            Number seq = (Number) em.createNativeQuery("SELECT nextval('defect_receipt_seq')").getSingleResult();
            d.receive("AS-" + now.toLocalDate().format(DateTimeFormatter.BASIC_ISO_DATE) + "-"
                    + String.format("%04d", seq.longValue()), now);
        } else if (d.getStatus() == DefectReport.Status.CANCELED) {
            throw ReservationException.of(Code.INVALID_STATE, "취소된 접수 요청이에요.");
        }
        return Card.of(d, businessDays(policy), warranty(policy, d.getCategory()), emergencyLine(policy));
    }

    @Transactional
    public Card cancel(Long reportId, Long householdId) {
        DefectReport d = reports.findByIdForUpdate(reportId)
                .filter(r -> r.getHousehold().getId().equals(householdId))
                .orElseThrow(() -> ReservationException.of(Code.NOT_FOUND, "접수 요청을 찾지 못했어요."));
        d.cancel();
        String policy = policyChunk().map(DocChunk::getText).orElse("");
        return Card.of(d, businessDays(policy), warranty(policy, d.getCategory()), emergencyLine(policy));
    }

    static int businessDays(String policy) {
        Matcher m = BUSINESS_DAYS.matcher(policy);
        return m.find() ? Integer.parseInt(m.group(1)) : 2;
    }

    /** 주말을 건너뛴 영업일(공휴일은 반영하지 않는다 — 가상 데이터 한계, 발표에서 밝힘). */
    static LocalDate addBusinessDays(LocalDate from, int days) {
        LocalDate d = from;
        int added = 0;
        while (added < days) {
            d = d.plusDays(1);
            if (d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY) {
                added++;
            }
        }
        return d;
    }

    /** 문서의 "하자담보 책임 기간" 줄에서 이 종류의 기간을 찾는다. 예: 도배 → "도배 2년". 없으면 null. */
    static String warranty(String policy, String category) {
        String line = policy.lines().filter(l -> l.contains("하자담보")).findFirst().orElse(null);
        if (line == null) {
            return null;
        }
        Map<String, String> found = new LinkedHashMap<>();
        Matcher m = WARRANTY.matcher(line.substring(line.indexOf(':') + 1));
        while (m.find()) {
            found.put(m.group(1).strip(), m.group(1).strip() + " " + m.group(2) + "년");
        }
        for (var e : found.entrySet()) {
            if (category.contains(e.getKey()) || e.getKey().contains(category)) {
                return e.getValue();
            }
        }
        return null;
    }

    static String emergencyLine(String policy) {
        return policy.lines().filter(l -> l.contains("긴급")).findFirst().map(String::strip).orElse(null);
    }
}
