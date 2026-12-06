<div align="center">
  <h1>🏠 한마디집사 · Hanmadi Butler</h1>
  <p><a href="https://github.com/happyzerojun/hanmadi-butler/actions/workflows/ci.yml"><img src="https://github.com/happyzerojun/hanmadi-butler/actions/workflows/ci.yml/badge.svg?branch=main" alt="CI"></a></p>
  <p><strong>입주민의 한마디를 단지 문서·도구·예약 규칙으로 처리하는 AI 아파트 생활 비서 백엔드</strong></p>
  <p>"지어내지 않는 AI"를 목표로 했어요. 근거가 없으면 거절하고, 숫자는 도구가 계산하고, 예약은 사람이 승인해야만 확정돼요.</p>
  <p>📅 <b>개발 기간</b> : 2026.11.26 ~ 2026.12.02 (1인, AI 해커톤 출품 준비로 시작) &nbsp;·&nbsp; 🧪 <b>테스트</b> 124개 (Testcontainers 실제 PostgreSQL)</p>
  <p>⚠️ 모든 단지·세대·문서·수치는 <b>가상 데이터</b>예요.</p>
</div>

## 🎯 한눈에 보기

| 문제 | 해결 | 증거 |
|---|---|---|
| LLM이 단지 규정을 **지어낸다** | BM25 + 벡터 하이브리드 검색 뒤에 **근거 판정 게이트**. 근거가 없으면 "찾지 못했어요" | 근거 없는 질문 거절: 시험 3/3 · 검증 5/5 · 가까운 오답 세트 7/10 |
| LLM이 **숫자를 틀린다** | 숫자는 도구가 계산, 답변의 모든 숫자를 도구 값과 대조하는 **NumberGuard** | 평가 310행에서 도구와 다른 숫자 **0** |
| 동시에 같은 좌석을 잡으면 **이중 예약** | 시설 행 **비관적 잠금** + PostgreSQL **`EXCLUDE` 제약** 두 겹 | 50세대 · 20석 동시 확정 → **정확히 20건**, 좌석 중복 0 |
| LLM이 **멋대로 예약을 확정**한다 | preview → 사람 승인 → REST confirm. LLM·MCP 경로에는 확정 기능 자체가 없음 | MCP `confirm=true` → `isError: CONFIRM_NOT_ALLOWED` |
| API 키 없으면 **아무것도 안 돈다** | `LlmClient` 어댑터 live / record / replay 3모드 + 템플릿 폴백 | 키 없이 검색·도구·예약·평가 전부 동작 |

## 💻 Tech Stack

| 구분 | 기술 |
| :--- | :--- |
| **Backend** | ![Java 21](https://img.shields.io/badge/Java_21-007396?style=flat&logo=openjdk&logoColor=white) ![Spring Boot 3.5](https://img.shields.io/badge/Spring_Boot_3.5-6DB33F?style=flat&logo=springboot&logoColor=white) ![Spring Data JPA](https://img.shields.io/badge/Spring_Data_JPA-6DB33F?style=flat&logo=spring&logoColor=white) ![Flyway](https://img.shields.io/badge/Flyway-CC0200?style=flat&logo=flyway&logoColor=white) ![Gradle](https://img.shields.io/badge/Gradle_8.14-02303A?style=flat&logo=gradle&logoColor=white) |
| **Database** | ![PostgreSQL 17](https://img.shields.io/badge/PostgreSQL_17-4169E1?style=flat&logo=postgresql&logoColor=white) ![pgvector](https://img.shields.io/badge/pgvector-4169E1?style=flat&logo=postgresql&logoColor=white) |
| **Search / AI** | ![Lucene 10 + Nori](https://img.shields.io/badge/Lucene_10_%2B_Nori-1E8C3A?style=flat&logo=apache&logoColor=white) ![e5-small ONNX int8](https://img.shields.io/badge/e5--small_ONNX_int8-005CED?style=flat&logo=onnx&logoColor=white) ![Spring AI MCP 1.1](https://img.shields.io/badge/Spring_AI_MCP_1.1-6DB33F?style=flat&logo=spring&logoColor=white) ![Claude API](https://img.shields.io/badge/Claude_API-D97757?style=flat&logo=anthropic&logoColor=white) |
| **Test / Infra** | ![JUnit5](https://img.shields.io/badge/JUnit5-25A162?style=flat&logo=junit5&logoColor=white) ![Testcontainers](https://img.shields.io/badge/Testcontainers-2496ED?style=flat&logo=docker&logoColor=white) ![Docker Compose](https://img.shields.io/badge/Docker_Compose-2496ED?style=flat&logo=docker&logoColor=white) |
| **Frontend** | ![HTML_CSS_JS](https://img.shields.io/badge/HTML_CSS_JS-E34F26?style=flat&logo=html5&logoColor=white) (데모용 단일 페이지) |

---

## 🏗 Architecture

```mermaid
flowchart LR
  Q["입주민 한마디"] --> R["Router<br/>(규칙 기반)"]
  R --> D["search_docs<br/>BM25 + 벡터 → RRF"]
  R --> E["get_energy_usage"]
  R --> F["reserve_facility<br/>(미리보기만)"]
  R --> H["request_defect_repair<br/>(미리보기만)"]
  D --> G["근거 판정 게이트"]
  G --> C["AnswerComposer<br/>LlmClient 또는 템플릿"]
  E --> C
  F --> C
  H --> C
  C --> N["NumberGuard"]
  N --> A["답변 + 출처 + AI가 한 일"]
  A -.사람 승인.-> K["REST confirm<br/>비관적 잠금 + EXCLUDE"]
  M["외부 AI 에이전트"] -->|MCP| D & E & F & H
```

- **LLM은 문장만 쓴다.** 라우팅·검색·계산·규칙 검사는 전부 코드다. 모델을 바꾸거나 빼도 결과의 사실관계가 바뀌지 않게 하려는 설계예요.
- **모듈 경계**: `core`(검색·LLM·대화·평가)는 아파트를 모르고, `domain`(complex·energy·reservation·defect)이 도구를 제공해요. 같은 서비스를 REST와 MCP 두 입구로 열어요.

---

## 🔥 기술적 도전과 해결

### 1. 이중 예약: 애플리케이션 잠금 + DB 제약 두 겹

**문제** 독서실 20석에 여러 세대가 같은 시간을 동시에 확정하면, "빈 좌석 조회 → 배정" 사이에 경쟁 조건이 생겨요.

**선택지 비교**

| 방법 | 장점 | 약점 |
|---|---|---|
| 낙관적 잠금(`@Version`) | 잠금 대기 없음 | 좌석 배정 + 하루 8시간 합계처럼 **여러 행에 걸친 규칙**은 못 지킴, 재시도 로직 필요 |
| 좌석 행 잠금 | 잠금 범위가 작음 | 하루 8시간 합계는 좌석과 무관해서 여전히 경쟁 |
| **시설 행 `PESSIMISTIC_WRITE` (채택)** | 확정을 시설 단위로 줄 세워 좌석·합계 규칙을 한 번에 지킴 | 시설 하나에 확정이 몰리면 직렬화 → 처리량 한계 |
| + **`EXCLUDE USING gist` (채택)** | 서비스에 버그가 있어도 DB가 겹친 확정을 거부 | PostgreSQL 전용, `btree_gist` 확장 필요 |

```sql
CONSTRAINT ex_seat_overlap EXCLUDE USING gist (seat_id WITH =, period WITH &&)
    WHERE (status = 'CONFIRMED')
```

**검증** (`ReservationConcurrencyTest`, Testcontainers PostgreSQL 17)
- 세대 50곳이 `CountDownLatch`로 동시에 확정 → **성공 20, `SLOT_CONFLICT` 30, 좌석 중복 0** (267ms)
- 서비스 잠금을 건너뛰고 같은 좌석을 직접 확정 → PostgreSQL이 `23P01 ex_seat_overlap`으로 거부
- 같은 승인 버튼을 동시에 두 번 → 확정 1건(멱등)

**트레이드오프** 시설 단위 직렬화라 한 시설에 초당 수백 건이 몰리면 병목이에요. 그 규모라면 좌석별 슬롯 테이블에 `INSERT ... ON CONFLICT`로 바꾸는 것을 검토해요(추정).

### 2. 지어내지 않는 RAG: 근거 판정 게이트 (실험 E1~E12)

**문제** 코사인 유사도만으로는 "답 있는 질문"(0.807~0.907)과 "답 없는 질문"(0.860~0.876)의 구간이 겹쳐서 구분되지 않았어요.

**해결 과정** 한 번에 하나만 바꾸고, 조정은 검증 세트로만, 시험 세트는 측정만 했어요.
- **E2** 코사인 하한 + 질문 핵심어 포함률 2단 게이트
- **E7(기각)** 핵심어 확인 범위를 문서 전체로 넓힘 → "주차장 도장 공사"처럼 다른 조항의 단어가 합쳐져 거짓 통과
- **E8(채택)** "핵심어가 **한 줄 안에** 함께 있는가"로 판정 → 근거 없음 4/5 → 5/5
- **E9c(채택)** 구어 한 방향 동의어(엘베 → 승강기, 윗집 발소리 → 층간소음) → 과잉 거절 19/22 → 22/22
- **E11d(채택)** "얼마·몇 개"를 물으면 근거 줄에 금액·개수 값이 있어야 통과 → 가까운 오답 5/10 → 7/10, 답 있는 질문 손실 0

**정직하게 밝히는 한계** 검증 세트를 보고 조정했기 때문에 검증 수치는 낙관적이에요. 조정에 쓰지 않은 2차 세트(DEV2)에서 근거 없음 4/6이고, 남은 실패는 예/아니오형 질문이에요. 전 과정은 [실험 기록](docs/eval/experiments.md)에 있어요.

### 3. 숫자 환각 차단: NumberGuard

에너지 질의에서 계산은 `get_energy_usage` 도구가 하고, 모델은 설명만 해요. 답변의 숫자·요일·시설 이름·동/호수를 도구 결과와 대조하고, 하나라도 다르면 템플릿 답으로 바꿔요. 일부러 틀린 응답("52% 늘었어요")을 넣는 시험 경로(`POST /api/demo/guard-test`)로 차단이 실제로 동작하는지 보여 줘요.

### 4. 키 없이도 재현되는 LLM 경계: live / record / replay

`LlmClient` 하나 뒤에 세 모드를 둬요. record는 (시나리오, 입력 해시)를 키로 응답을 저장하고, replay는 같은 입력에 같은 응답을 돌려줘요. 그래서 CI나 키가 없는 PC에서도 테스트·평가·데모가 결정적으로 돌아요. 실제 Claude 답변 64건(영상 장면 + 평가 문항)을 `scripts/record-all.sh`로 한 번 녹화해 `seed/recordings`에 커밋했고, 이 녹화본으로 낸 답변 56건에서 도구와 다른 숫자는 0건이었어요.

### 5. 저사양 환경: 임베딩 int8 압축

`multilingual-e5-small`을 ONNX int8(118MB, 원본 470MB)로 바꿔 측정했어요. hit@1·MRR·게이트 판정이 원본과 같아서 int8을 채택했어요. 앱 최대 메모리는 약 1.06GB(힙 768MB)로, 8GB 노트북에서 돌아가요.

---

## ✅ 평가

<!-- eval-table:start (./gradlew eval이 docs/eval/results-latest.md에서 자동 생성) -->
| 세트 | hit@1 | MRR | 답할지 말지 | 근거 없음 거절 | 답했고 1위가 정답 | 라우팅 | 도구와 다른 숫자 |
|---|---|---|---|---|---|---|---|
| 시험 세트(TEST) | 15/15 | 1.000 | 18/18 | 3/3 | 15/15 | 20/20 | 0 |
| 검증 세트(DEV) | 16/17 | 0.951 | 22/22 | 5/5 | 16/17 | 22/22 | 0 |
| 3차 검증 세트(DEV3, '가까운 오답' 근거 없음 조정용) | 10/10 | 1.000 | 17/20 | 7/10 | 10/10 | 20/20 | 0 |
| 2차 검증 세트(DEV2, 조정 후 재측정) | 12/14 | 0.929 | 16/20 | 4/6 | 10/12 | 20/20 | 0 |
<!-- eval-table:end -->

**검색 방식 비교** (hit@1 / MRR, 동의어 끔 기준으로 방식만 비교)

| 세트 | BM25 | 벡터 | 하이브리드(RRF) | 하이브리드 + 동의어 |
|---|---|---|---|---|
| 검증 DEV (문서 17) | 12/17 · 0.799 | 14/17 · 0.875 | 14/17 · 0.882 | **16/17 · 0.951** |
| 2차 검증 DEV2 (문서 14, 조정에 안 씀) | 9/14 · 0.750 | 11/14 · 0.863 | 11/14 · 0.893 | **12/14 · 0.929** |

BM25는 구어·바꿔 말하기에 약하고, 벡터는 "연락처" 같은 정확한 단어 매칭에 약해요. RRF로 합치면 두 세트 모두에서 가장 안정적이었어요.

- `./gradlew eval`이 이 표를 자동 생성하고, `ReadmeEvalTableTest`가 README와 결과 파일이 같은지 확인해요.

**응답 지연** (M2 · 힙 768MB · LLM 호출 제외)

| 순차 p50 / p95 | 문서 검색 p50 | 에너지 도구 p50 |
|---|---|---|
| 45ms / 93ms | 46ms | 70ms |

**동시 요청 개선** (문서 질문 반복, 3회 중앙값, 요청 전부 성공, [측정과 원인](docs/eval/concurrency.md))

| 동시 수 | 처리량 전 → 후 (req/s) | p50 전 → 후 (ms) | p95 전 → 후 (ms) |
|---|---|---|---|
| 1 | 23.3 → 52.2 | 37 → 19 | 85 → 24 |
| 10 | 34.4 → **241.7** | 252 → **37** | 485 → 71 |
| 20 | 34.0 → 242.4 | 535 → 73 | 833 → 158 |

- **원인**: 임베딩 추론이 `synchronized`라 한 번에 하나만 돌았어요. 구간별로 재 보니 동시 10개에서 요청당 300ms 중 256ms가 임베딩 락 대기였고, Hikari 풀 크기·GC 변경은 효과가 없었어요.
- **조치**: 추론 락 제거 + 형광펜 후보 줄 임베딩 LRU 캐시(최대 1,024줄, 키는 줄 내용). 변수를 하나씩 바꿔 보면 락 제거만 p50 69ms, 캐시만 83ms, 둘 다 41ms였어요.
- **캐시만 따로 JFR로 재검증**: 원본 → 캐시 → 원본 → 캐시 순서로 번갈아 잰 동시 10개 p50이 281·311ms → 99·87ms, 요청당 임베딩 모니터 대기가 271·293ms → 84·78ms였어요. 평가 문서 질문 80개의 답변·출처·형광펜 위치는 캐시 전후 모두 같았어요.
- **트랜잭션 분리**: 검색·모델 호출을 DB 트랜잭션 밖으로 빼, 모델 응답 1초를 흉내 낸 동시 50개 시험에서 처리량이 9.5 → 46.8 req/s, 그동안 다른 단순 조회 p50이 17.8초 → 2ms가 됐어요.
- 한계: 작은 고정 문서 세트에서 캐시가 채워진 뒤의 값이에요. 부하 생성기와 앱·DB가 같은 기기예요.

---

## ✨ 화면

**▶ 내레이션 시연 영상 (2분, 장면 5개: 공지·에너지·예약·하자 AS·숫자 가로채기)**

https://github.com/user-attachments/assets/158a764d-c08b-4aa5-9786-bd1fb30c02d5

<sub>재생이 안 되면 [영상 파일](docs/media/hanmadi-demo.mp4)을 직접 열어 주세요.</sub>

실제 Claude 답변을 record 모드로 한 번 녹화한 뒤, replay 모드로 띄운 앱에서 자동 실행한 화면이에요. API는 부르지 않아요. 숫자 옆 `✓ 도구` 표시는 NumberGuard가 그 숫자를 도구 값과 대조해 통과시킨 것이에요.

**장면 A · 공지·규칙 질의** 근거가 없으면 거절하고, 관리사무소가 공지를 올리면 같은 질문에 출처와 함께 답해요.

<img src="docs/images/demo/scene-a-notice.gif" width="720" alt="공지·규칙 질의 시연"/>

**장면 B · 에너지 조회** 사용량·증감률은 도구가 계산하고, 모델은 설명만 써요. 답변의 숫자 8개가 모두 도구 값과 일치해요.

<img src="docs/images/demo/scene-b-energy.gif" width="720" alt="에너지 조회 시연"/>

**장면 C · 독서실 예약** 6시간 요청은 규칙(1회 최대 4시간)에 걸려 4시간 확인 카드로 바뀌고, 입주민이 승인해야만 확정돼요.

<img src="docs/images/demo/scene-c-reservation.gif" width="720" alt="독서실 예약 시연"/>

GIF는 `node scripts/record/make-gifs.js`로, 영상은 `scripts/video/`의 장면 드라이버와 대본으로 다시 만들 수 있어요(앱을 replay 모드로 띄운 상태에서). 목소리는 macOS 내장 음성(유나), 배경음은 직접 합성한 곡이에요.

| 공지·규약 질의 | 에너지 조회 | 시설 예약 |
|---|---|---|
| <img src="docs/images/screens/scene-a.png" width="280"/> | <img src="docs/images/screens/scene-b.png" width="280"/> | <img src="docs/images/screens/scene-c.png" width="280"/> |

| 숫자 가로채기 시험 | 하자 AS 접수 | MCP 확정 거부 |
|---|---|---|
| <img src="docs/images/screens/scene-guard.png" width="280"/> | <img src="docs/images/screens/scene-as.png" width="280"/> | <img src="docs/images/screens/mcp-confirm.png" width="280"/> |

---

## 🚀 실행

준비물: Docker Desktop, JDK 21

```bash
cp .env.example .env            # DB_PASSWORD 설정. ANTHROPIC_API_KEY는 선택
docker compose up -d            # PostgreSQL + pgvector (localhost:55432)
./gradlew downloadModel         # 처음 1회, 임베딩 모델 118MB
./gradlew bootRun               # http://localhost:8090  (?video=1 후 0 키: 전 장면 자동 실행)
./gradlew test                  # Testcontainers 통합 테스트
./gradlew eval                  # 평가 → docs/eval/results-latest.md
```

- API 키가 없으면 녹화본(`seed/recordings`)을 재생하고, 녹화본이 없으면 템플릿 답변을 써요.
- MCP 서버: `http://localhost:8090/mcp` (도구 4개). `sh scripts/mcp-check.sh list|search|confirm`
- 데모 기준 시각은 재현을 위해 `2026-11-30(월) 10:00 KST`로 고정돼 있어요.
- 저사양(8GB) 실행법: [docs/low-memory.md](docs/low-memory.md)

## 📂 구조

```
src/main/java/com/hanmadi/butler/
  core/      ingest · search · llm · assistant · conversation · eval   (도메인 무관)
  domain/    complex · energy · reservation · defect                    (아파트 도메인)
  api/       REST 컨트롤러        mcp/  MCP 도구 4개
src/main/resources/db/migration/   Flyway 스키마 (EXCLUDE 제약 포함)
seed/      가상 단지 문서 10개, 에너지 CSV, 평가 문항 세트
docs/      설계 문서, 평가 결과, 실험 기록
```

## 📋 문서

- [설계 문서](docs/design.md): 요구사항, ERD, API, 근거 판정 설계
- [평가 결과](docs/eval/results-latest.md) · [실험 기록 E1~E12](docs/eval/experiments.md) · [응답 지연](docs/eval/latency.md)
- [해커톤 준비 자료](docs/archive/hackathon/): 발표 초안, 영상 콘티 (참고용)

---

<div align="center">
  <sub>한마디집사 · 1인 개발 · <a href="https://github.com/happyzerojun">happyzerojun</a> · 가상 단지·가상 데이터</sub>
</div>
