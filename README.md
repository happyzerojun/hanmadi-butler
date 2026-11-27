# 한마디집사 (Hanmadi Butler)

> SVC Seoul 현대건설 AI 해커톤 · 공모과제 (1) AI 아파트 생활 비서
> **모든 단지·세대·문서·수치는 가상 데이터입니다.** 실제 단지, 실제 관리규약, 실제 개인정보를 쓰지 않습니다.

입주민이 채팅창에 한마디로 묻거나 부탁하면, 단지 문서에서 **출처와 함께** 답하고, 숫자는 **도구가 계산**하고, 예약은 **확인 카드 승인 후에만** 실행하는 대화 계층입니다. 기존 단지 앱 위에 얹는 것을 전제로 합니다.

## 시나리오 3개

| 장면 | 예시 질문 | 핵심 |
|---|---|---|
| A. 공지·규약 질의 | "다음 주에 엘리베이터 점검 있어?" / "수영장 운영 시간 알려줘" | 출처 문단 표시, 근거 없으면 "찾지 못했다" |
| B. 에너지 조회 | "이번 달 전기 왜 많이 나왔어?" | 전월·유사 면적대 대비를 도구가 계산, 모델은 설명만 |
| C. 시설 예약 | "토요일 오후 2시에 독서실 3시간 잡아줘" | 확인 카드 → 승인 시 확정, 규칙 위반은 거절 + 대안 |

## 구조

```
질문 → Router(규칙) → search_docs / get_energy_usage / reserve_facility(미리보기)
     → 근거 없음 게이트 → AnswerComposer(LLM 또는 템플릿) → NumberGuard → 답변 + 출처 + 도구 호출
예약 확정: 화면의 승인 버튼 → REST만 가능 (LLM·MCP 경로 없음)
```

- 검색: Lucene + Nori BM25 와 로컬 임베딩(multilingual-e5-small, ONNX) 벡터 검색의 하이브리드(RRF)
- DB: PostgreSQL 17 + pgvector. 예약 겹침은 `EXCLUDE` 제약으로 DB가 최종 차단
- LLM: `LlmClient` 어댑터 뒤 live / record / replay 3모드. 키가 없어도 템플릿 답변으로 끝까지 동작
- 설계 문서: [docs/design.md](docs/design.md)

## 기술 스택

| 구분 | 사용 |
|---|---|
| 언어·프레임워크 | Java 21, Spring Boot 3.5.16, Spring AI 1.1.8 |
| DB | PostgreSQL 17 + pgvector (Docker), Flyway |
| 검색 | Lucene 10 + Nori, ONNX Runtime (e5-small) |
| 테스트 | JUnit 5, Testcontainers |
| 빌드 | Gradle 8.14.8 wrapper |

## 실행 방법 (Windows·Mac 공통)

준비물: Docker Desktop, JDK 17 이상(빌드는 Gradle이 JDK 21을 자동으로 받아 씁니다).

```bash
cp .env.example .env            # Windows PowerShell: Copy-Item .env.example .env
                                # .env의 DB_PASSWORD를 바꿉니다
docker compose up -d            # DB (localhost:55432)
./gradlew downloadModel         # 처음 1회: 임베딩 모델(118MB)을 .cache/models에 받습니다
./gradlew bootRun               # Windows: .\gradlew.bat bootRun  → http://localhost:8090
./gradlew test                  # Testcontainers로 실제 PostgreSQL+pgvector 테스트
./gradlew eval                  # 평가 20문항(시험)+12문항(검증) → build/eval/latest/summary.md, results.csv
```

- 저장소는 **영문 경로**에 두세요(예: `C:\dev\hanmadi-butler`). 한글 경로는 네이티브 라이브러리 로딩 문제가 생길 수 있습니다.
- **Windows 사용자 이름이 한글이면** Gradle 작업 데몬이 `ClassNotFoundException: GradleWorkerMain`으로 실패합니다(실측). Gradle 홈을 영문 경로로 한 번만 지정하세요.
  ```powershell
  [Environment]::SetEnvironmentVariable('GRADLE_USER_HOME', 'C:\dev\.gradle-home', 'User')
  ```
  새 터미널부터 적용됩니다. 테스트의 임시 폴더와 Mockito 에이전트는 빌드 설정에서 이미 영문 경로로 돌려 두었습니다.
- 데모 기준 시각은 `2026-11-30(월) 10:00 KST`로 고정되어 있습니다(`app.demo.*`). 영상·평가 재현을 위해서입니다.
- API 키는 환경변수(`.env`의 `ANTHROPIC_API_KEY`)로만 넣습니다. 저장소에 키를 넣지 않습니다.

## 저사양 실행 (Windows 8GB 현장 노트북)

현장 노트북 기준: RAM 8GB, Docker(WSL) 메모리 3GB 제한. 맥에서 같은 제한(DB 컨테이너 512MB, 앱 힙 768MB)으로 영상 자동 실행(`?video=1`, `0` 키)과 평가를 끝까지 돌려 확인했습니다(2026-11-27).

| 구성 요소 | 최대 메모리(실측, Mac) | 비고 |
|---|---|---|
| 앱 (jar 직접 실행, 힙 768MB) | 약 1.06GB | 힙 + 임베딩 모델(ONNX int8) 네이티브 메모리 |
| DB 컨테이너 (512MB 제한) | 약 56MB | 문서가 작아 여유가 큼 |
| 평가 `gradlew eval` | 약 1.0GB | 앱과 동시에 돌리지 않습니다 |
| Gradle 데몬 | 약 0.86GB | **현장에서는 띄우지 않습니다** (아래 jar 실행) |

Windows 수치는 Mac 실측에서 옮긴 추정입니다. 12/7 전 리허설에서 작업 관리자로 다시 확인합니다.

```powershell
# 처음 1회(집에서): 빌드와 모델 받기, 그 다음 Gradle 데몬 종료
.\gradlew.bat bootJar downloadModel
.\gradlew.bat --stop
# DB(512MB 제한)
docker compose -f compose.yaml -f compose.lowmem.yaml up -d
# 앱(jar 직접 실행, 힙 768MB) → http://localhost:8090/?video=1
powershell -ExecutionPolicy Bypass -File scripts\run-lowmem.ps1
```

- Mac/Linux는 `scripts/run-lowmem.sh`. 개발 중 Gradle로 띄울 때는 `./gradlew bootRun -PlowMem`.
- **테스트(`gradlew test`, Testcontainers DB가 하나 더 뜸)와 앱 실행을 동시에 하지 않습니다.** 테스트 JVM(768MB) + 테스트 DB + Gradle 데몬 + 앱이 겹치면 8GB를 넘길 수 있습니다(추정). 테스트 후 `gradlew --stop`.
- WSL 안에는 DB 하나만 띄웁니다. 다른 Docker 프로젝트 컨테이너는 끕니다.
- `%UserProfile%\.wslconfig` 예시: `[wsl2]` 아래 `memory=3GB`.
- 화면 녹화 프로그램과 브라우저 탭 하나 외의 앱은 닫습니다.

### 12/7 전 Windows 리허설 체크리스트 (1회)

- [ ] `git pull` 후 `.\gradlew.bat bootJar downloadModel`, `.\gradlew.bat --stop`
- [ ] `GRADLE_USER_HOME`이 영문 경로인지 확인(한글 사용자 이름일 때)
- [ ] `.wslconfig` 3GB, 다른 컨테이너 모두 정지, `docker compose -f compose.yaml -f compose.lowmem.yaml up -d`
- [ ] `scripts\run-lowmem.ps1`로 기동, 기동 시간 기록
- [ ] `http://localhost:8090/?video=1`에서 `0` 키: A → B → C → AS 끝까지, 장면 A 첫 질문은 "찾지 못했어요"
- [ ] 작업 관리자에서 java 최대 메모리, 전체 메모리 사용률 기록(목표: 전체 85% 미만, 추정 기준)
- [ ] 녹화 프로그램을 켠 상태로 한 번 더 자동 실행(끊김 여부)
- [ ] 인터넷을 끄고 자동 실행(replay·템플릿만으로 도는지)
- [ ] 앱 종료 후 `.\gradlew.bat eval` 단독 실행, 결과 파일 생성 확인

## 블라인드 평가(사람이 쓴 질문, AI 미열람)

개발에 쓴 AI가 본 적 없는 질문으로 정확도를 잰다. 시험 세트(20문항)는 설계 중에 AI가 읽었기 때문이다.

1. `seed/eval/holdout_questions.md`의 표에 질문을 한 줄씩 쓴다(형식은 파일 안내 참고: H번호, 질문, 정답 문서 번호 또는 `없음`, 유형).
2. `docker compose up -d` 후 `./gradlew eval`
3. `build/eval/latest/summary.md`의 "블라인드 세트" 표가 점수다. 문항별 결과는 `holdout-detail.md`에 따로 저장되며, 개발 중 AI는 이 두 파일(질문 파일과 상세 결과)을 열지 않는다.

## LLM과 MCP

- LLM 모드: `app.llm.mode` 또는 `POST /api/llm/mode {"mode":"RECORD"}`. 키(`ANTHROPIC_API_KEY`)가 없으면 자동으로 녹화본 재생, 녹화본도 없으면 템플릿 답변.
- 녹화본 내보내기: `POST /api/llm/recordings/export` → `seed/recordings/*.json`(커밋해서 다른 PC에서도 같은 답 재생).
- MCP 서버(Streamable HTTP): `http://localhost:8090/mcp`. 도구 `search_docs`, `get_energy_usage`, `reserve_facility`(미리보기만, `confirm=true` 거부).

## 폴더 구조

```
seed/docs/      가상 단지 문서 10개 (RAG 대상)
seed/energy/    가상 세대 에너지 사용량 CSV (12개월)
seed/eval/      평가 문항: eval_questions.md(시험 20) · dev_questions.md(검증 12)
src/main/java/com/hanmadi/butler/
  core/         범용 코어: ingest · search · llm · assistant · conversation · eval
  domain/       아파트 도메인: complex · energy · reservation
  common/       데모 기준 시각 등 공통
src/main/resources/db/migration/   Flyway 스키마
docs/           설계 문서, 평가 결과
```

## 사전 제작분 / 기간 중 제작분

대회 안내에 따라 사전 제작분과 해커톤 기간 중 제작분을 구분합니다. 12/7 이전 마지막 커밋에 `pre-hackathon` 태그를 달고, 기간 중 커밋 메시지에는 `[period]`를 붙입니다. GitLab 푸시 이력과 태그가 증빙입니다.

| 구분 | 내용 | 시점 |
|---|---|---|
| 사전 제작 | 가상 데이터, 검색·도구·예약 규칙, 채팅 UI, 평가 러너, LLM 어댑터 | 2026-11-26 ~ 12-06, `pre-hackathon` 태그 |
| 기간 중 제작 | 멘토 피드백 반영, 에너지 해석·확인 카드 개선, 응답 재녹화, 평가 재실행, 시연 영상, 발표 자료 | 2026-12-07 ~ 12-09, 커밋 `[period]` |

## 진행 현황

- [x] 설계 확정 (docs/design.md v1.0)
- [x] 스켈레톤, Docker Compose, Flyway V1 스키마, JPA 엔티티, 스키마·시드 정합성 테스트
- [x] 시드 로더, 청킹, BM25·벡터·하이브리드 검색, 근거 없음 게이트([실험 기록](docs/eval/experiments.md))
- [x] 에너지 도구, 예약 도메인(규칙·확정 트랜잭션), REST API
- [x] 라우터, 템플릿 답변, NumberGuard, 채팅 UI(http://localhost:8090)
- [x] 평가 러너(`./gradlew eval`), 데모 초기화([최신 결과](docs/eval/results-latest.md))
- [x] LLM 어댑터 3모드(live·record·replay), MCP 서버(`http://localhost:8090/mcp`, 도구 3개, 예약 확정 불가)
