# 한마디집사 설계 문서 (v1.0, 2026-11-26 확정)

v1.0(11/26): D1~D9 확정. v0.2(11/26): D1 Windows 확정, 평가 사이클 8.3 추가, 11장 일정에 12/7 멘토링 반영·12/9 23:30 발송·12/10 개발 없음 반영.

작성일: 2026-11-26. 기준: SVC_01(요구사항·ERD·API), SVC_02(시드·평가·영상), 시드 원본 12개.
상태: **확정(v1.0)**. 10장 결정 D1~D9는 2026-11-26 사용자가 확정했다. 이후 변경은 이 문서에 변경 이력으로 남긴다.
표기: "추정"은 실측 전 가정, "확인 필요"는 근거를 아직 못 찾은 것.

---

## 0. 요약

- 구조 원칙 한 줄: **흐름은 코드가 정하고, 숫자는 도구가 계산하고, 실행은 사람이 누르고, LLM은 근거 안에서 문장만 쓴다.**
- 키 없이도(템플릿 답변) 시나리오 3개가 끝까지 돈다. 키가 생기면 같은 흐름에 LLM 문장만 얹고, 그 응답을 녹화해 영상은 replay로 찍는다.
- 시드 원본을 정독하다 설계에 영향을 주는 어긋남 5건을 찾았다(1장). 그중 2건은 사용자 결정이 필요하다.

---

## 1. 시드 정독으로 찾은 어긋남과 대응

| # | 발견 | 영향 | 대응(추천) |
|---|---|---|---|
| 1 | 04_커뮤니티시설 문서에서 시간 예약 규칙(1회 4시간·하루 8시간)은 **독서실에만** 있다. 피트니스는 "예약 없이 자율 이용", 게스트룸은 **1박 단위·월 2박**이다. 독서실은 "**좌석별** 시간 예약"이다 | SVC_01 ERD의 facility 공통 컬럼(max_hours 등)이 세 시설에 맞지 않는다. 시설 단위로 시간 겹침을 막으면 한 세대가 독서실 전체를 막는 모순이 생긴다 | facility에 `booking_type`(HOURLY·NIGHTLY·NONE)을 두고, 예약 실행은 **독서실만**. 독서실은 좌석 테이블을 두고 좌석 단위로 겹침을 막는다(결정 D5·D6) |
| 2 | 영상 장면 B의 "겨울철 전열 기구 사용이 원인일 수 있습니다"는 **09_에너지_절감_안내에 근거가 없다**(09의 겨울 항목은 가스·난방뿐) | 근거 없는 원인 문장은 "추측 금지" 규칙 위반이고, 심사에서 지적받을 수 있다 | 09 문서 전기 항목에 겨울철 전열 기구 한 줄을 추가(문서 본문 변경이라 사용자 승인 필요) 또는 원인 문장을 빼고 비교 수치와 절감 방법만 말한다(결정 D8) |
| 3 | 평가 7번 "102동 **엘리베이터** 점검 언제야?"의 정답 06 문서는 "**승강기**"라고만 쓴다. 반면 01 관리규약에는 "엘리베이터"가 3번 나온다 | BM25만 쓰면 01이 06보다 위로 올라갈 가능성이 크다(추정). 장면 A 첫 질문도 같은 단어다 | 동의어 사전(엘리베이터=승강기 등 소수)을 질의 확장에 쓰고, 평가표에 "동의어 사전 켬/끔" 행을 따로 넣어 숨기지 않는다. 벡터 검색이 이 경우를 잡는지도 같이 보여 준다 |
| 4 | "다음 주에 엘리베이터 점검"(12/8), "이번 달 전기"(2026-11), "토요일 독서실"(14일 이내)은 모두 **오늘 날짜**에 따라 답이 바뀐다. 영상 녹화일(12/9)에는 "이번 달"이 12월이라 데이터가 없다 | 재녹화 때마다 답이 달라지거나 깨진다(NFR-01 위반) | 데모 기준 시각을 설정값으로 고정한다. 추천 **2026-11-30(월) 10:00 KST**: 다음 주=12/7~13(12/8 포함), 이번 달=11월, 이번 주 토요일=12/5(14일 이내) 모두 맞는다(결정 D7) |
| 5 | 근거 없음 3문항이 모두 다른 문서와 단어가 강하게 겹친다. "수영장 **운영 시간**"↔04, "놀이터 **이용 시간**"↔04, "내년 **관리비** 인상률"↔01·08 | 검색 점수 하나만으로 임계값을 정하면 근거 없음 판정이 흔들린다(추정) | 점수 임계값 + 핵심어 포함률 2단 게이트(5.4절). 임계값은 평가 20문항이 아닌 별도 개발용 질문으로 조정해 과적합을 피한다(결정 D9) |

부수적으로 확인한 것(조치 불필요): CSV 2026-11 전기 340kWh, 전월 240, 유사 면적대 240 → 둘 다 +41.67%, 정수 반올림 +42%로 SVC_02와 일치. 05 단수 공지(12/12)는 데모 기준일 이후라 "언제 해?"에 정상 답변 가능.

---

## 2. 실행 환경 결정

| 항목 | 결정 | 근거 |
|---|---|---|
| 개발 PC | Windows 11 PC (현장 노트북도 Windows). Mac은 보조 | 현장 환경에서 먼저 돌아야 안전하다 |
| 저장소 경로 | **`C:\dev\hanmadi-butler`** (영문 경로, 결정 D1) | 사용자 폴더 경로에 한글(`나영준`)이 있다. ONNX Runtime 네이티브 DLL, DJL 캐시, 일부 Gradle 플러그인은 Windows의 비ASCII 경로에서 로딩 실패 사례가 있다(추정, 실측으로 확인). 저장소와 모델 캐시를 영문 경로에 두면 위험이 사라진다 |
| JDK | Java 21, Gradle 툴체인 자동 다운로드(foojay) | PC에는 JDK 22만 있다. Gradle은 22로 실행하고 컴파일·실행은 21 툴체인으로 고정 |
| 빌드 | Gradle 8.14.8 wrapper, 단일 Spring Boot 앱 | 멀티 모듈 Gradle은 1인 5일에 비용이 크다. 모듈 경계는 Spring Modulith 검증 테스트로 강제(3장) |
| Spring | Spring Boot **3.5.16** + Spring AI **1.1.8** (결정 D3) | "3.x" 확정 결정을 따른다. Spring AI 1.1.x가 Boot 3.5 계열이다. 대안은 Boot 4.0.x + Spring AI 2.0.x(최신이지만 예제가 적고 3.x 결정을 바꿔야 함). Boot 3.5의 OSS 지원 종료 시점은 확인 필요 |
| DB | `pgvector/pgvector:pg17` Docker, 호스트 포트 **55432** | 이 PC에 로컬 PostgreSQL 17 서비스(수동 시작)가 있어 5432 충돌 가능 |
| 앱 포트 | **8090** | 8080은 이미 다른 프로세스가 쓰고 있다 |
| 스키마 | Flyway 마이그레이션 + JPA `ddl-auto=validate` | EXCLUDE 제약, 생성 컬럼, vector 타입은 JPA 자동 생성으로 표현할 수 없다 |
| 검색 라이브러리 | Lucene 10.x + lucene-analysis-nori (메모리 인덱스) | 문서 30여 청크라 앱 기동 시 DB에서 재구성해도 1초 미만(추정) |
| 임베딩 | `intfloat/multilingual-e5-small` ONNX (384차원), ONNX Runtime Java 직접 호출 | 노트북 CPU에서 빠르고 외부 API가 없다. 모델 파일은 저장소에 넣지 않고 Gradle 작업으로 내려받는다(MIT 라이선스, 크기 확인 필요) |
| UI | Spring이 서빙하는 정적 HTML + JS 한 장 | Node 빌드가 없어 Windows·Mac 차이가 없다. 영상용 화면 한 장이면 충분하다 |
| 시간대 | JVM `Asia/Seoul` 고정, DB `TIMESTAMP`(시간대 없음) + 앱 Clock 주입 | OS 시간대와 무관하게 같은 결과 |

### Windows·Mac 공통 실행 방식
```
docker compose up -d          # DB만 띄운다
./gradlew downloadModel       # 처음 1회, 임베딩 모델 내려받기 (.cache/models)
./gradlew bootRun             # Windows: .\gradlew.bat bootRun
./gradlew test                # Testcontainers로 실제 PostgreSQL+pgvector 테스트
./gradlew eval                # 평가 러너, build/eval/ 아래 md·csv 출력
```
- 셸 스크립트(.sh/.ps1)를 만들지 않는다. 모든 작업은 Gradle task 또는 docker compose라 OS 차이가 없다.
- `.gitattributes`: `* text=auto eol=lf`, `*.bat *.cmd eol=crlf`, `gradlew eol=lf`, 바이너리(onnx·png·jar) 지정.
- 경로는 전부 설정값(`app.seed-dir`, `app.model-dir`)이고 기본값은 저장소 기준 상대 경로다.
- 인코딩: 소스·리소스·시드 전부 UTF-8, `compileJava.options.encoding = 'UTF-8'`.
- 비밀값: `ANTHROPIC_API_KEY`는 환경변수만. `.env`는 `.gitignore`에 넣고 `.env.example`만 커밋.

---

## 3. 모듈·패키지 경계

기본 패키지 `com.hanmadi.butler`. 주제가 12/7 멘토링 후 바뀔 수 있어 **범용 코어**와 **아파트 도메인**을 나눈다. 도메인이 바뀌면 `domain.*`과 `seed/`만 갈아 끼운다.

```
com.hanmadi.butler
├─ core/                      범용 코어 (도메인 단어 없음)
│  ├─ ingest/                 시드 로더, 마크다운 청커, 증분 색인, 데모 초기화
│  ├─ search/                 Bm25Index(Lucene+Nori), Embedder(ONNX e5), VectorStore(pgvector),
│  │                          HybridRetriever(RRF), AnswerabilityGate(근거 없음 판정)
│  ├─ llm/                    LlmClient 인터페이스, Live/Recording/Replay 구현, 녹화 저장소
│  ├─ assistant/              Router, Orchestrator, AnswerComposer(LLM/템플릿), NumberGuard
│  ├─ tool/                   Tool 계약(이름·인자·결과), ToolCallLogger
│  ├─ conversation/           채팅 세션·메시지·도구 호출 기록 엔티티
│  └─ eval/                   평가 러너, 지표 계산, md·csv 리포터
├─ domain/                    아파트 도메인 (얇게)
│  ├─ complex/                단지·세대 (가상 단지 1개, 세대 1개)
│  ├─ energy/                 EnergyQueryService + get_energy_usage 도구
│  └─ reservation/            ReservationService, 규칙 검사기, reserve_facility 도구
├─ adapter/                   외부 연동 지점 (NFR-06: 실제 연동 시 이 3개만 교체)
│  ├─ DocumentSource          시드 파일 → (실제) 단지 앱 공지 API
│  ├─ EnergyMeterSource       CSV → (실제) 원격 검침 API
│  └─ ReservationBackend      로컬 DB → (실제) 커뮤니티 예약 시스템
├─ api/                       REST 컨트롤러, 오류 응답, X-Household-Id 처리
├─ mcp/                       Spring AI MCP 서버 (도구 4개: 위 3개 + request_defect_repair, 같은 서비스로 노출)
└─ common/                    DemoClock, 오류 코드, JSON 유틸
```

의존 규칙(Modulith 테스트로 검증):
- `core.*`는 `domain.*`을 모른다. 도메인은 `core.tool.Tool`을 구현해 등록만 한다.
- `api`·`mcp`는 서비스만 호출한다. 컨트롤러와 MCP가 **같은 서비스**를 쓰므로 REST와 MCP 결과가 다를 수 없다.
- LLM을 부르는 곳은 `core.assistant.AnswerComposer` 한 곳뿐이다.

---

## 4. ERD 확정안 (SVC_01 3장 대비)

### 4.1 변경점과 이유
| 테이블 | 변경 | 이유 |
|---|---|---|
| facility | `booking_type`(HOURLY·NIGHTLY·NONE), `seat_count` 추가. 규칙 컬럼 nullable, `max_nights_per_month` 추가 | 어긋남 1. 세 시설의 규칙 형태가 다르다 |
| **facility_seat (신규)** | id, facility_id, seat_no | 독서실은 좌석별 예약. 겹침 금지를 좌석 단위로 건다 |
| reservation | `seat_id`(confirm 때 배정), `expires_at`(PREVIEW 만료), `period`(생성 컬럼 tsrange), `canceled_reason` 추가. **EXCLUDE 2개** | 좌석 겹침 금지 + 같은 세대 같은 시간 중복 금지. PREVIEW는 제약 대상에서 제외 |
| household | `area_band` 추가('84') | 유사 면적대 평균과 연결 |
| doc | `doc_no`('01'~'11'), `source_path` 추가, (complex_id, doc_no) 유니크 | 평가 정답이 파일 번호라 번호로 맞춘다 |
| doc_chunk | `ordinal`, `embedding vector(384)`, (doc_id, chunk_hash) 유니크 | 증분 색인 판단과 출처 순서 |
| energy_usage | type을 ELECTRICITY·GAS·WATER, value `numeric(10,2)`, (household_id, month, type) 유니크 | 같은 달 중복 적재 방지 |
| energy_peer_avg | (complex_id, area_band, month, type) 유니크 | 같은 이유 |
| chat_message | `citations` jsonb, `route`, `not_found` 추가 | 화면 재생과 평가에서 다시 쓴다 |
| tool_call_log | args·result jsonb | 그대로 |
| llm_recording | `prompt_version`, `scenario_key`는 라벨로만. 유니크 (scenario_key, input_hash) 유지 | 프롬프트를 바꾸면 해시가 바뀌어 재녹화가 필요함을 드러낸다 |
| eval_question | `expected_doc_id` → `expected_doc_no`(nullable), `expected_kind`(DOC·NOT_FOUND·TOOL), `split`(TEST·DEV) | 정답 표기가 파일 번호이고, 개발용 질문을 분리한다 |
| eval_run | `search_mode`(BM25·VECTOR·HYBRID), `config` jsonb(임계값·동의어 여부), `git_commit` | 3가지 방식 비교와 재현 |
| eval_result | `rank_of_expected`, `route`, `latency_ms` 추가 | MRR과 응답 시간 계산 |

### 4.2 핵심 DDL (Flyway V1 발췌)
```sql
CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE reservation (
  id            BIGSERIAL PRIMARY KEY,
  facility_id   BIGINT NOT NULL REFERENCES facility(id),
  household_id  BIGINT NOT NULL REFERENCES household(id),
  seat_id       BIGINT REFERENCES facility_seat(id),
  start_at      TIMESTAMP NOT NULL,
  end_at        TIMESTAMP NOT NULL,
  period        TSRANGE GENERATED ALWAYS AS (tsrange(start_at, end_at, '[)')) STORED,
  status        VARCHAR(12) NOT NULL CHECK (status IN ('PREVIEW','CONFIRMED','CANCELED')),
  expires_at    TIMESTAMP,
  created_at    TIMESTAMP NOT NULL,
  confirmed_at  TIMESTAMP,
  canceled_reason VARCHAR(40),
  CHECK (end_at > start_at),
  CHECK (status <> 'CONFIRMED' OR seat_id IS NOT NULL),
  -- 같은 좌석의 확정 예약끼리 시간 겹침 금지
  CONSTRAINT ex_seat_overlap EXCLUDE USING gist
    (seat_id WITH =, period WITH &&) WHERE (status = 'CONFIRMED'),
  -- 같은 세대가 같은 시설을 같은 시간에 두 번 확정 금지
  CONSTRAINT ex_household_overlap EXCLUDE USING gist
    (household_id WITH =, facility_id WITH =, period WITH &&) WHERE (status = 'CONFIRMED')
);
```
- 벡터 인덱스는 **두지 않는다**. 청크가 30여 개라 정확 검색(전수 비교)이 더 빠르고 결과가 항상 같다(NFR-01). HNSW는 근사 검색이라 재현성을 해칠 수 있다. 발표에서는 "실 단지 규모에서는 HNSW 추가"로 말한다.

### 4.3 관계 (변경 반영)
- complex 1:N household, facility, doc, energy_peer_avg
- facility 1:N facility_seat, reservation / facility_seat 1:N reservation
- household 1:N reservation, energy_usage, chat_session
- doc 1:N doc_chunk / chat_session 1:N chat_message 1:N tool_call_log
- eval_run 1:N eval_result N:1 eval_question

---

## 5. 질문 처리 흐름

### 5.1 한 턴의 흐름
```mermaid
flowchart LR
  Q[질문] --> R{Router<br/>규칙 기반}
  R -->|문서| S[search_docs]
  R -->|에너지| E[get_energy_usage]
  R -->|예약| P[reserve_facility<br/>confirm=false]
  R -->|범위 밖| O[OUT_OF_SCOPE 응답]
  S --> G{AnswerabilityGate}
  G -->|통과| C[AnswerComposer]
  G -->|실패| N[찾지 못함 + 관리사무소 안내]
  E --> T[절감 안내 검색<br/>09 문서 해당 항목] --> C
  P --> K[확인 카드 반환<br/>LLM 거치지 않음]
  C --> V{NumberGuard}
  V -->|통과| A[답변 + 출처 + 도구 호출 표시]
  V -->|불일치| F[템플릿 답변으로 대체<br/>+ 불일치 기록]
  K -.사용자가 버튼 클릭.-> CF[POST /confirm]
```

### 5.2 단계별 책임
| 단계 | 하는 일 | LLM 사용 |
|---|---|---|
| Router | 키워드·패턴 규칙으로 4분류. 예약 동사(잡아줘·예약), 에너지 명사+사용량·요금·많이, 그 외 문서. 문서 게이트 실패 + 단지 어휘 없음이면 범위 밖 | 없음(결정 D4) |
| 슬롯 파싱 | 에너지: 월(이번 달·지난달·7월), 종류(기본 전기). 예약: 시설, 날짜(토요일·내일·12월 5일), 시작 시각(오후 2시), 길이(3시간). 데모 기준 시각 기준으로 해석 | 없음. 빠진 슬롯은 되묻는다 |
| 도구 | 숫자와 규칙 판단 전부. 비율은 정수 % 반올림(HALF_UP)으로 도구가 확정 | 없음 |
| AnswerComposer | 근거(청크·도구 결과)만 넣고 문장 작성. 근거가 부족하면 정확히 `NOT_FOUND` 출력하도록 지시. 키 없음·replay 미스면 **템플릿 답변** | 있음(유일한 지점) |
| NumberGuard | 답변 속 숫자(날짜·시각·%·단위 포함)를 뽑아, 도구 결과·인용 청크·질문에 있는 숫자 집합에 없으면 불일치. 불일치면 템플릿으로 대체하고 지표에 기록 | 없음 |
| 확인 카드 | 예약은 미리보기 결과를 그대로 카드로 보낸다. **확정은 화면 버튼 → REST만 가능**. LLM·MCP 응답 어디에도 확정 경로가 없다(NFR-04) | 없음 |

- 템플릿 답변 예: "102동 승강기 2호기 점검은 2026년 12월 8일(화) 오전 10시 ~ 오후 3시입니다. [출처: 06 승강기 정기 점검 안내]". 출처 청크에서 문장을 그대로 뽑아 쓰므로 키가 없어도 틀린 숫자가 나올 수 없다. 서류 탈락·키 지연 시에도 시연 가능한 바닥이 된다.

### 5.3 LLM 어댑터
- `LlmClient.chat(LlmRequest) -> LlmResponse`. 구현: `LiveClaudeClient`(Spring AI Anthropic), `RecordingClient`(live 호출 후 저장), `ReplayClient`(저장분 반환, 없으면 `LLM_UNAVAILABLE` → 템플릿으로 대체).
- `input_hash = SHA-256(정규화 JSON{model, prompt_version, system, messages, temperature})`. 
- 녹화본은 DB와 함께 `seed/recordings/*.json`으로 내보내 커밋한다. 데모 초기화와 다른 PC(현장 노트북)에서도 같은 녹화를 쓴다.
- live 모드도 temperature 0. 모델 ID는 설정값(12/2 키 수령 후 결정).

### 5.4 검색 파이프라인
1. **청크 분할**: `##` 섹션 단위. 01 관리규약은 섹션 안에서 `제n조` 단위로 한 번 더 나눈다(출처를 조문 단위로 보여 주기 위해). 제목이 없는 짧은 공지(05·06·07·08·10)는 문서 1개 = 청크 1개. 색인 텍스트는 `문서 제목 > 섹션\n본문`. 예상 청크 수 30개 안팎(추정).
2. **BM25**: Lucene 메모리 인덱스, Nori(KoreanAnalyzer, 복합명사 MIXED 분해), 사용자 사전(층간소음·관리비·연체료·독서실·게스트룸·피트니스·승강기 등), 필드 가중치 제목 2 · 본문 1. 질의 때만 동의어 확장(엘리베이터→승강기 등, 사전은 `seed/search/synonyms.txt`로 공개).
3. **벡터**: e5 규칙대로 청크는 `passage: `, 질의는 `query: ` 접두어. L2 정규화 후 pgvector 코사인(`<=>`) 정확 검색.
4. **결합**: 각 방식 상위 20개를 RRF(k=60)로 합친다. 점수 척도가 다른 두 방식을 정규화 없이 순위로만 합칠 수 있어 튜닝 변수가 적다.
5. **근거 없음 게이트**(어긋남 5 대응): 아래 둘 다 통과해야 답한다.
   - (a) 1위 청크의 벡터 코사인 ≥ τ (개발용 질문으로 조정, 초기값 추정 0.80)
   - (b) 질의 핵심어 포함률 ≥ 0.5: Nori로 뽑은 명사에서 일반어(시간·이용·운영·몇·언제·알려줘 등 공개 목록)를 빼고, 동의어 포함으로 상위 3개 청크에 나오는 비율
   - 예: "수영장 운영 시간" → 핵심어 {수영장} → 0/1 → 찾지 못함. "내년 관리비 인상률" → {내년, 관리비, 인상률} → 1/3 → 찾지 못함. "밤 10시 이후 층간소음 기준 데시벨" → {밤, 층간소음, 기준, 데시벨} → 3/4 → 통과.
   - RRF 점수는 순위 기반이라 절대 임계값으로 쓰지 않는다.
6. **반환**: 게이트 통과 시 상위 3개 청크를 출처(문서명·섹션·원문 문단·점수)로 반환.
7. **증분 색인(FR-03)**: 공지 저장 → 청크별 `chunk_hash` 비교 → 바뀐 청크만 임베딩·DB 갱신 → Lucene은 해당 doc_id 문서만 삭제 후 재추가. 소요 시간을 응답에 담아 영상에 보여 준다.

---

## 6. API 계약 (SVC_01 4장 대비 변경점만)

공통: 헤더 `X-Household-Id`(데모 고정값 1, 없으면 1). 모든 응답에 `virtualData: true`.

| API | 변경 |
|---|---|
| POST /api/chat | 응답에 `numberCheck:{passed, mismatches[]}`, `answerSource:"LLM"|"TEMPLATE"`, 에너지 답변에 `footer:"숫자는 도구가 계산, 모델이 만든 값 아님"` 추가. `confirmCard`에 `facility, date, start, end, hours, expiresAt` |
| POST /api/reservations/preview | 요청 `{facility, date, start, hours}`(time→start로 이름 통일). 규칙 위반이면 422 `{code:"RULE_VIOLATION", rule:"MAX_HOURS_PER_BOOKING", message, alternatives:[{start,end,hours}]}` |
| POST /api/reservations/{id}/confirm | 같은 요청 반복 시 같은 결과(멱등). 만료된 미리보기는 410 `PREVIEW_EXPIRED`. 좌석 없음 409 `SLOT_CONFLICT`, 세대 중복 409 `HOUSEHOLD_OVERLAP` |
| POST /api/reservations/{id}/cancel | PREVIEW 취소만 "카드 취소". CONFIRMED 취소는 이용 1시간 전까지(04 문서 규칙) |
| GET /api/energy/usage | 응답 비율은 정수 %, `peerAreaBand:"84"` 추가 |
| POST /api/docs | 응답에 `chunksUpdated` 추가 |
| POST /api/eval/run | 요청 `{searchMode?, llmMode?}`. 생략 시 3방식 모두 |
| GET /api/demo/clock | 신규. 데모 기준 시각 조회(화면 상단에 표시) |

오류 코드 추가: `PREVIEW_EXPIRED`, `HOUSEHOLD_OVERLAP`, `NEEDS_SLOT`(빠진 슬롯 되묻기).

MCP 도구는 SVC_01 4.2의 3개에 하자 AS 접수 미리보기(`request_defect_repair`, 11/27 추가)를 더해 4개다. 단 `reserve_facility`는 MCP에서 `confirm=true`를 **거부**한다(확정은 사람 버튼만). SVC_01 원안과 다른 점이라 확인 받는다(결정 D4에 포함).

---

## 7. 예약 규칙과 동시성

### 7.1 규칙 검사 순서 (미리보기와 확정에서 같은 검사기를 쓴다)
1. 예약 가능 시설인가(booking_type=HOURLY). 피트니스는 "예약 없이 이용 가능" 안내(04 문서 인용), 게스트룸은 결정 D6에 따름
2. 과거 시각이 아닌가 / 이용일이 오늘부터 14일 이내인가
3. 운영 시간 안인가(독서실 06:00~23:00)
4. 1회 4시간 이하인가 → 위반 시 대안: 같은 시작 시각 4시간
5. 그날 같은 세대의 확정 합계 + 이번 건 ≤ 8시간인가 → 대안: 남은 시간만큼
6. 같은 세대 같은 시간 확정 예약이 없는가
7. 빈 좌석이 있는가

### 7.2 확정 트랜잭션
```
BEGIN
  SELECT ... FROM facility WHERE id=? FOR UPDATE       -- (구현 변경) 시설 단위로 확정을 줄 세움: 좌석 배정·하루 8시간 합계 경쟁을 한 번에 막는다
  SELECT ... FROM reservation WHERE id=? FOR UPDATE    -- 미리보기 상태·만료 확인, 이미 확정이면 그대로 반환(멱등)
  규칙 1~6 재검사 (미리보기 이후 상황이 바뀌었을 수 있음)
  빈 좌석 1개 선택 (seat_no 오름차순)
  UPDATE reservation SET status='CONFIRMED', seat_id=?, confirmed_at=now
COMMIT
-- 시설 잠금 덕분에 좌석 경쟁은 생기지 않는다. 그래도 EXCLUDE에 걸리면(버그) 롤백하고 409 SLOT_CONFLICT
```
- 서비스 검사가 1차, DB EXCLUDE가 최종 방어선이다. 서비스에 버그가 있어도 겹친 확정 예약은 DB에 들어갈 수 없다(발표 포인트).
- 미리보기는 좌석을 잡지 않는다. 만료(기본 5분)되면 확정 불가.

### 7.3 예약 테스트 (Testcontainers, 실제 PostgreSQL)
| 테스트 | 기대 |
|---|---|
| 3시간 미리보기 | PREVIEW 1건, CONFIRMED 0건 |
| 6시간 요청 | 422 + 4시간 대안 |
| 15일 뒤 요청 | 422 ADVANCE_DAYS |
| 22:00 시작 3시간 | 422 운영 시간 |
| 같은 날 4+4 확정 후 1시간 더 | 422 하루 8시간 |
| 같은 세대 같은 시간 2건 확정 | 두 번째 409 HOUSEHOLD_OVERLAP |
| 두 스레드가 같은 미리보기 동시 확정 | 확정 1건, 결과 동일(멱등) |
| 좌석 1개 남은 상태에서 두 세대 동시 확정 | 1건 성공, 1건 409 |
| 만료된 미리보기 확정 | 410 |

---

## 8. 평가 설계

### 8.1 두 단계로 나눈다
| 단계 | 대상 | LLM | 지표 |
|---|---|---|---|
| 1. 검색 | 문서 15문항 × {BM25, 벡터, 하이브리드} × 동의어 {켬, 끔} | 불필요 | hit@1·3·5, MRR, 근거 없음 3문항 게이트 정확도 |
| 2. 끝까지 | 20문항 전체, 하이브리드 | replay 또는 템플릿 | 라우팅 정확도, 인용률, 근거 없음 정확도, 도구와 다른 숫자 횟수(목표 0), 응답 시간 p50·p95 |
| 3. 예약 | 7.3 테스트 표 | 불필요 | 통과/실패 (JUnit 리포트) |

### 8.2 과적합 방지
- `eval_questions.md` 20문항은 **시험용(TEST)** 으로만 쓴다. 임계값 τ, 일반어 목록, 동의어 사전은 별도 **개발용(DEV) 질문 10~15개**로 조정한다(결정 D9). 개발용 질문은 시험 문항을 바꿔 말한 것이 아니라 문서의 다른 내용을 묻는다.
- 결과표에 "조정은 DEV, 보고는 TEST" 한 줄을 넣는다. 질의응답 대비다.

### 8.3 한 번에 하나만 바꾸는 평가 사이클
- 세트 구분: **고정 세트**(eval_questions.md 20문항, 보고용, 절대 수정 안 함)와 **검증 세트**(DEV 질문, 조정용). 12/5~12/6 세미나 메모(AgentOps·Foundry 평가 세션)가 오면 이 구조에 맞춰 보완한다.
- 실험 단위: 설정 하나(예: 동의어 켬, τ 0.80→0.82, 청크 규칙 변경)만 바꾸고 두 세트를 모두 돌린다. 검증 세트에서 좋아지고 고정 세트에서 나빠지지 않을 때만 채택한다.
- `eval_run.config`에 바꾼 항목 1개(`changed`)와 이전 실행 id(`baseline_run_id`)를 저장한다. `./gradlew eval --baseline=<runId>`가 전후 비교 표(지표별 이전·이후·차이)를 summary.md에 같이 쓴다.
- 누적 기록 `docs/eval/experiments.md`: 실험 번호, 바꾼 것, 검증·고정 세트 hit@3·MRR·근거 없음 정확도 전후, 채택 여부. 발표 "증거" 슬라이드와 질의응답("어떻게 개선했나")에 그대로 쓴다.

### 8.4 출력
- `./gradlew eval` → `build/eval/<runId>/summary.md`, `results.csv`, 같은 내용이 eval_run·eval_result에 저장. 커밋 해시를 같이 남긴다.
- summary.md는 PPT에 그대로 붙일 수 있는 표 형식(방식별 비교 표 1장 + 끝까지 지표 표 1장).

---

## 9. 재현성·데모 초기화

- 고정 요소: 데모 기준 시각(D7), 시드 파일, 정확 벡터 검색, Lucene 결정적 정렬(점수 동률 시 doc_no·ordinal 순), replay 녹화본, temperature 0.
- `POST /api/demo/reset`: 예약·채팅·평가 결과 삭제 → 시드 재적재 → 11번 공지(FR-03 시연용) 제거 → 색인 재구성. 녹화본(llm_recording)은 지우지 않는다.
- 화면 상단: "가상 단지·가상 데이터" 배지 + "데모 기준 시각 2026-11-30(월) 10:00".

---

## 10. 결정 기록 (2026-11-26 전부 추천안으로 확정)

| # | 결정 | 확정안 | 검토한 대안 | 이유 |
|---|---|---|---|---|
| D1 | 작업 위치 | **확정: 이 Windows PC `C:\dev\hanmadi-butler`** | - | 현장이 Windows. 한글 사용자 경로를 피한다 |
| D2 | GitLab 저장소 생성과 사용자명 | Claude가 생성(사용자명 happyzerojun, push 시 private 자동 생성) | 사용자가 웹에서 생성 | 사용자가 위임함 |
| D3 | 버전 | **확정: Boot 3.5.16 + Spring AI 1.1.8 + Java 21** | Boot 4.0.x + Spring AI 2.0.x | "3.x" 결정 유지, 자료가 많다 |
| D4 | LLM의 역할 | **확정: 코드가 라우팅·도구 호출을 정하고 LLM은 답변 문장만. MCP의 confirm=true 거부** | LLM이 도구를 고르는 에이전트형 | 재현성, 숫자 0 불일치, 확인 카드 우회 경로 0을 구조로 보장. 키가 없어도 돈다. 에이전트형은 "AI다움"은 크지만 replay가 깨지기 쉽다 |
| D5 | 독서실 좌석 | **확정: 좌석 테이블 + 좌석·세대 EXCLUDE 2개, 가상 좌석 20석** | 시설 전체를 자원 1개로(좌석 없음) | 04 문서의 "좌석별 예약"과 맞고 EXCLUDE를 제대로 보여 준다. 좌석 수는 문서에 없어 가상값을 정해야 한다 |
| D6 | 예약 실행 범위 | **확정: 독서실만 예약. 피트니스는 "예약 없이 이용" 안내, 게스트룸은 문서 답변만** | 게스트룸 1박 예약도 구현 | 영상 장면 C는 독서실뿐. 범위 확대 금지 규칙 |
| D7 | 데모 기준 시각 | **확정: 2026-11-30(월) 10:00 KST 고정** | 실제 현재 시각 | 장면 A·B·C 질문이 모두 맞는 유일한 주간 |
| D8 | 장면 B 원인 문장 | **확정: 09 문서 "전기" 항목에 한 줄 추가**: "겨울철 전기장판·온풍기 같은 전열 기구는 전기 사용을 크게 늘린다. 난방은 보일러를 우선 쓰고 전열 기구 사용 시간을 줄인다." | 원인 문장 없이 비교 수치와 절감 방법만 | 원인 가능성을 문서 인용으로 말할 수 있어 "추측 금지"와 영상 콘티를 둘 다 지킨다. 문서 본문 변경이라 승인 필요 |
| D9 | 검증 세트(8.3 평가 사이클) | **확정: DEV 질문 12개를 내가 초안 작성, 사용자 확인 후 `seed/eval/dev_questions.md`로 추가** | 평가 20문항으로 바로 조정 | 시험 문항으로 조정하면 수치가 과대평가되고 질의응답에서 약점이 된다 |

Claude가 정한 기술 세부: Flyway, 단일 앱 + Modulith, 정적 HTML UI, e5-small 384차원, RRF k=60, 포트 55432·8090, 벡터 인덱스 없음, 비율 정수 반올림.

### 10.2 화면·기능 결정 (2026-11-26 사용자 확정, 전부 A안)
| # | 결정 | 확정안 |
|---|---|---|
| Q1 | 출처 표시 | 근거 칸 전체 + 답이 든 줄 형광펜(질문 토큰과 가장 많이 겹치는 줄, 코드로 결정) |
| Q2 | 새 공지 즉시 반영 장면 | **영상 필수 장면(11/27 상향: 심사 니즈 예측 반영)**. 영상에 넣는다. `seed/demo/11_공지_주차장도장공사.md`로 "찾지 못함 → 공지 올림 → 같은 질문에 답함". 평가 문항 제외, 데모 초기화 때 삭제 |
| Q3 | 동의어 사전 | 사용(`seed/search/synonyms.txt`). 평가표에 켬/끔 결과를 둘 다 공개 |
| Q4 | 찾지 못함 문구 | "단지 문서에서 관련 내용을 찾지 못했어요. 관리사무소에 문의해 주세요." 번호를 지어내지 않는다 |
| Q5 | 출처 개수 | 형광펜 근거 1개 크게 + 나머지 2개는 "다른 근거 보기"로 접기(점수 표시) |
| Q6 | 에너지 비교 | 전월 대비 + 유사 면적대 평균 대비 두 가지 |
| Q7 | 에너지 그래프 | 12개월 막대그래프, 이번 달 강조. 값은 도구 결과 그대로 |
| Q8 | 확인 카드 | "빈 좌석 자동 배정" 표시, 승인 후 좌석 번호 표시 |
| Q9 | 규칙 위반 | 거절 사유 + 대안 카드(예: 4시간 14:00~18:00) 한 번 누르면 예약 |
| Q10 | 예약 조회·변경 | 만들지 않는다. 카드의 취소 버튼만 |
| Q11 | 화면 구성 | 가운데 휴대폰 채팅 + 오른쪽 "AI가 한 일" 패널(도구·인자·점수·시간) |
| Q12 | 브랜딩 | (11/26 수정) 고급 주거 앱 느낌의 차분한 그린·네이비 톤을 참고한 "한마디집사" 자체 디자인. 실제 로고·워드마크·상표명(힐스테이트, 마이 힐스)은 앱 화면에 넣지 않고 "가상 단지·컨셉 시안" 배지 유지. 현대건설 연결은 발표 PPT의 "마이 힐스에 얹은 모습" 컨셉 목업으로 보여 준다 |
| Q13 | 말투·첫 화면 | "~요" 체 2~3문장, 예시 질문 버튼 3개(촬영 때 한 질문은 직접 타이핑) |
| Q14 | 영상 장면 C 순서 | (11/27) "6시간 요청 → 거절 + 4시간 대안 카드 → 대안 버튼 한 번으로 확정"을 한 흐름으로 찍는다. 3시간 승인 장면을 먼저 찍으면 대안(14~18시)이 같은 세대 중복으로 거절되기 때문이다. SVC_02 5장 콘티 갱신 필요 |
| Q15 | 기능 보강(11/27) | 이어서 말하기(예약·에너지), 음성 입력(크롬 내장 인식, 인터넷 필요 — 발표에서 밝힘), 답변 진행 단계 표시(실제 처리 순서·시간), 선택 기능 5: 하자보수 AS 접수(10번 문서 규칙 + 확인 카드 + 접수번호, MCP 도구). 6·7·8(내 예약 보기, 게스트룸, 관리비)은 미룸 |
| Q16 | 평가 표 확장(11/27) | 문항별 응답 시간·답변 출처(LLM/템플릿)·토큰·추정 비용 열 추가. 단가는 설정값(claude-opus-5-5 $4/$20 per MTok) |

### 나중에 정할 것 (지금 막히지 않음)
- Claude 모델 ID: 12/2 키 수령 후.
- 가상 단지명 "한울마을" 실제 단지 중복 여부: 시연 전 검색(확인 필요).
- SVC_01 갱신 제안: 실행 환경(Mac→Windows), ERD 변경점, 데모 기준 시각.

---

## 11. 구현 순서 (설계 확정 후, SVC_01 6장 1주차 기준)

1. 11/26~27: 저장소·스켈레톤·compose·Flyway V1·엔티티 → 시드 로더·정합성 테스트 → 청커·BM25·임베딩·하이브리드·게이트 → 검색 평가 1단계
2. 11/28: 에너지 도구, 예약 도메인(규칙·확정 트랜잭션·테스트 7.3), REST
3. 11/29: 라우터·슬롯 파서, 템플릿 답변, NumberGuard, 채팅 UI
4. 11/30~12/1: LLM 어댑터 3모드·녹화 내보내기, 평가 2단계, 데모 초기화, MCP 서버
5. 12/2: 키 수령 시 live·record, 시나리오 3개 녹화 1차
6. 12/3~12/6: 안정화, 문제정의 1장·10분 발표 대본. 12/5~12/6 세미나 평가 메모 반영(8.3)
7. 12/7 이전 마지막 커밋에 `pre-hackathon` 태그 (사전 개발 인정 범위는 주최 답변 대기)
8. 12/7 현장: 멘토링 질문 10개(평가 기준, 영상 필수 장면, 현실 제약, AI가 답하면 안 되는 질문 기준, 가짜 데이터 감점 여부, 문서 RAG 평가, 수치 조건, 차별점, 심사위원 구성, 후속 지원) 답을 요구사항·시나리오에 반영. 시나리오 의존 로직은 Router 규칙·슬롯 파서·프롬프트·`domain.*`에만 있어 여기만 고친다
9. 12/8~12/9: 기간 중 개선(커밋에 `[period]`), 재녹화, 평가 재실행, 영상, PPT. **12/9 23:30 전 이메일 발송 완료**(마감 12/10 03:00)
10. 12/10: Qwen 본선, SVC 개발 없음. 밤 리허설 1회 / 12/11 아침 리허설 1회. 12/7 다른 그룹 발표 피드백과 12/11 앞 팀 Q&A로 예상 질문 3개 보정
