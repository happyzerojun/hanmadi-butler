<div align="center">
  <h1>🏠 한마디집사 · Hanmadi Butler</h1>
  <p><strong>입주민의 한마디에 단지 문서로 답하고, 숫자는 도구가 계산하고, 예약은 확인한 뒤에만 잡는 AI 아파트 생활 비서입니다.</strong></p>
  <p>기존 단지 앱 위에 얹는 대화 계층이에요. 공지·규약 질의, 에너지 조회, 시설 예약, 하자 AS 접수를 말 한마디로 처리해요.</p>
  <p>📅 <b>개발 기간</b> : 2026.11.26 ~ 2026.12.09 &nbsp;·&nbsp; 🏆 <b>SVC Seoul 현대건설 AI 해커톤 · 공모과제 (1) AI 아파트 생활 비서</b></p>
  <p>⚠️ <b>모든 단지·세대·문서·수치는 가상 데이터예요.</b> 실제 단지, 실제 관리규약, 실제 개인정보를 쓰지 않아요.</p>
</div>

## 📖 실행 주소

| 환경 | 주소 | 비고 |
|---|---|---|
| 로컬 데모 | <a href="http://localhost:8090">http://localhost:8090</a> | `?video=1`은 영상용 화면, `0` 키로 전 장면 자동 실행 |
| MCP 서버 | `http://localhost:8090/mcp` | 도구 4개(예약 확정·AS 접수 확정 불가) |

<sub>대회 규정상 시연은 영상으로만 해요. 공개 배포 서버는 없어요.</sub>

## 📋 문서

- <a href="docs/design.md">설계 문서</a> : 요구사항, 구조, ERD, API, 근거 판정 설계
- <a href="docs/eval/results-latest.md">평가 결과</a> : 시험(TEST 20) · 검증(DEV 22 · DEV3 20) · 2차 검증(DEV2 20), 검색 방식 3가지 비교
- <a href="docs/eval/experiments.md">실험 기록</a> : E1~E12, 바꾼 것 하나씩과 채택·기각 이유
- <a href="docs/video-conti.md">영상 콘티</a> · <a href="docs/presentation-draft.md">발표 초안</a> · <a href="docs/my-hills-mapping.md">현대건설 적용 매핑</a>

## 👥 팀원

<table align="center">
  <tbody>
    <tr>
      <td align="center">
        <a href="https://gitlab.com/happyzerojun">
          <b>영준</b>
        </a>
        <br /><sub><b>기획, 백엔드, 검색·평가, AI 비서, 화면</b></sub>
      </td>
    </tr>
  </tbody>
</table>

---

## 💻 Tech Stacks

| 구분 | 기술 스택 (Tech Stack) |
| :--- | :--- |
| **Frontend** | ![HTML_CSS_JS](https://img.shields.io/badge/HTML_CSS_JS-E34F26?style=flat&logo=html5&logoColor=white) ![Web Speech API](https://img.shields.io/badge/Web_Speech_API-4285F4?style=flat&logo=googlechrome&logoColor=white) |
| **Backend** | ![Java 21](https://img.shields.io/badge/Java_21-007396?style=flat&logo=openjdk&logoColor=white) ![Spring Boot 3.5](https://img.shields.io/badge/Spring_Boot_3.5-6DB33F?style=flat&logo=springboot&logoColor=white) ![Spring Data JPA](https://img.shields.io/badge/Spring_Data_JPA-6DB33F?style=flat&logo=spring&logoColor=white) ![Gradle 8.14](https://img.shields.io/badge/Gradle_8.14-02303A?style=flat&logo=gradle&logoColor=white) <br> ![JUnit5](https://img.shields.io/badge/JUnit5-25A162?style=flat&logo=junit5&logoColor=white) ![Testcontainers](https://img.shields.io/badge/Testcontainers-2496ED?style=flat&logo=docker&logoColor=white) |
| **AI** | ![Spring AI MCP 1.1](https://img.shields.io/badge/Spring_AI_MCP_1.1-6DB33F?style=flat&logo=spring&logoColor=white) ![Claude API](https://img.shields.io/badge/Claude_API-D97757?style=flat&logo=anthropic&logoColor=white) ![e5-small ONNX int8](https://img.shields.io/badge/e5--small_ONNX_int8-005CED?style=flat&logo=onnx&logoColor=white) ![Lucene 10 + Nori](https://img.shields.io/badge/Lucene_10_%2B_Nori-1E8C3A?style=flat&logo=apache&logoColor=white) |
| **Database** | ![PostgreSQL 17](https://img.shields.io/badge/PostgreSQL_17-4169E1?style=flat&logo=postgresql&logoColor=white) ![pgvector](https://img.shields.io/badge/pgvector-4169E1?style=flat&logo=postgresql&logoColor=white) ![Flyway](https://img.shields.io/badge/Flyway-CC0200?style=flat&logo=flyway&logoColor=white) |
| **Infrastructure** | ![Docker Compose](https://img.shields.io/badge/Docker_Compose-2496ED?style=flat&logo=docker&logoColor=white) |
| **Collaboration** | ![Git](https://img.shields.io/badge/Git-F05032?style=flat&logo=git&logoColor=white) ![GitLab](https://img.shields.io/badge/GitLab-FC6D26?style=flat&logo=gitlab&logoColor=white) ![Claude Code](https://img.shields.io/badge/Claude_Code-D97757?style=flat&logo=anthropic&logoColor=white) |

---

## ✨ 주요 기능

> 아래 화면은 `main` 코드를 그대로 띄우고 **가상 단지·가상 데이터**로 찍었어요(영상 모드, 2026-11-27). 실제 개인정보는 없어요.

### 1. 공지·규약 질의 (장면 A)

"다음 주에 엘리베이터 점검 있어?"에 단지 문서의 **출처 문단과 근거 줄**을 같이 보여 줘요. 근거가 없으면 지어내지 않고 "찾지 못했어요"라고 답해요.

- 검색은 BM25(Lucene + Nori)와 로컬 임베딩 벡터 검색을 RRF로 합친 하이브리드예요. 시험 세트 hit@1 15/15
- 근거 판정: 의미 유사도와 "질문 핵심어가 단지 문서의 한 줄 안에 함께 있는가"를 둘 다 봐요(E8). "엘베·음쓰·윗집 발소리" 같은 구어는 한 방향 동의어로 문서 표현과 맞춰요(E9c). 근거 없는 질문은 시험 3/3, 검증 5/5 거절. "샤워실 몇 시까지·스티커 얼마"처럼 시설은 있는데 묻는 값이 문서에 없는 '가까운 오답'은, 묻는 형식(금액·개수)의 값이 근거 줄에 없으면 거절해요(E11). 조정용 DEV3 근거 없음 5→7/10, 답 있는 질문 손실 0([실험 기록](docs/eval/experiments.md))
- 관리자가 새 공지를 올리면 증분 색인으로 **같은 질문에 바로** 답해요("주차장 도장 공사 언제야?": 올리기 전 거절 → 올린 뒤 답함)

<p align="center"><img src="docs/images/screens/scene-a.png" width="880" alt="장면 A 공지 질의"/></p>

### 2. 에너지 조회 (장면 B)

"이번 달 전기 왜 많이 나왔어?"에 전월·같은 평형대 평균과의 차이를 **도구가 계산**하고, 모델은 설명만 해요.

- 답변 속 숫자가 도구 값과 다르면 NumberGuard가 막아요. 숫자마다 출처(`340kWh ← get_energy_usage · 2026-11 electricity_kwh`)를 꼬리표로 보여 주고, 요일·시설 이름·동/호기도 근거와 대조해요. 평가에서 도구와 다른 숫자를 말한 횟수 **0**
- 원인은 단정하지 않고, 에너지 절감 안내 문서에서 근거 줄을 인용해요

<p align="center"><img src="docs/images/screens/scene-b.png" width="880" alt="장면 B 에너지 조회"/></p>

**가로채기 시험 장면**: 실제 답변 경로에 일부러 틀린 모델 응답("전월보다 52% 늘었어요")을 넣으면, NumberGuard가 52%를 근거에 없는 숫자로 잡고 도구 값(42%) 템플릿 답으로 바꿔요. 화면에 "시험" 배지로 밝히고, 운영 LLM 설정은 바꾸지 않아요(`POST /api/demo/guard-test`, `app.demo.enabled=true`일 때만).

<p align="center"><img src="docs/images/screens/scene-guard.png" width="880" alt="가로채기 시험 장면"/></p>

### 3. 시설 예약 (장면 C)

"토요일 오후 2시에 독서실 6시간 잡아줘"처럼 규칙을 어기면 거절하고 **대안 확인 카드**를 띄워요. 사람이 [예약]을 눌러야만 확정돼요.

- 규칙(1회 4시간, 하루 8시간, 14일 전, 충돌)은 서비스 코드가 검사하고, 겹침은 DB `EXCLUDE` 제약이 최종으로 막아요
- 확정은 화면의 승인 버튼 → REST로만 가능해요. LLM과 MCP 경로에는 확정 기능이 없어요

<p align="center"><img src="docs/images/screens/scene-c.png" width="880" alt="장면 C 시설 예약"/></p>

### 4. 하자 AS 접수

"욕실 타일이 깨졌어"를 접수 확인 카드로 만들고, 승인하면 접수번호를 발급해요.

<p align="center"><img src="docs/images/screens/scene-as.png" width="880" alt="하자 AS 접수"/></p>

### 5. 같은 도구를 MCP로 (외부 AI 에이전트용)

앱 화면과 같은 서비스를 MCP 도구 4개로 열어요. 아래는 외부 AI 없이 `curl`(JSON-RPC)로 직접 부른 화면이에요(`sh scripts/mcp-check.sh list|search|confirm`, 앱을 띄운 뒤).

| ① 도구 목록 | ② search_docs: 근거 문단과 출처 | ③ confirm=true 거부 |
|---|---|---|
| <img src="docs/images/screens/mcp-tools.png" width="300" alt="MCP 도구 목록"/> | <img src="docs/images/screens/mcp-search.png" width="300" alt="MCP search_docs 호출"/> | <img src="docs/images/screens/mcp-confirm.png" width="300" alt="MCP 예약 확정 거부"/> |

- 예약 확정·AS 접수 확정은 MCP에서 도구 오류(`isError: true`, `CONFIRM_NOT_ALLOWED`)로 거부해요. 확정은 입주민이 앱의 확인 카드에서 승인할 때만 일어나요

---

## 🏗 System Architecture

```mermaid
flowchart LR
  Q["입주민 한마디"] --> R["Router (규칙)"]
  R --> D["search_docs<br/>BM25 + 벡터 하이브리드"]
  R --> E["get_energy_usage"]
  R --> F["reserve_facility<br/>(미리보기만)"]
  R --> H["request_defect_repair<br/>(AS 접수 미리보기만)"]
  D --> G["근거 판정<br/>(유사도 + 한 줄 핵심어)"]
  G --> C["AnswerComposer<br/>LLM 또는 템플릿"]
  E --> C
  F --> C
  H --> C
  C --> N["NumberGuard<br/>숫자 검사"]
  N --> A["답변 + 출처 + AI가 한 일"]
  A -.승인 버튼.-> K["REST 확정<br/>(EXCLUDE 제약)"]
```

<details open>
<summary><b>1. LLM은 어댑터 뒤에</b></summary>
<ul>
  <li><code>LlmClient</code> 뒤 live / record / replay 3모드. 키가 없어도 녹화본이나 템플릿 답변으로 끝까지 동작해요</li>
  <li>영상은 replay(녹화 응답)로 만들어요. 대회 규정상 외부 AI 실시간 연결 시연은 하지 않아요</li>
</ul>
</details>

<details>
<summary><b>2. LLM과 MCP 사용법</b></summary>

- LLM 모드: `app.llm.mode` 또는 `POST /api/llm/mode {"mode":"RECORD"}`. 키(`ANTHROPIC_API_KEY`)가 없으면 자동으로 녹화본 재생, 녹화본도 없으면 템플릿 답변.
- 녹화본 내보내기: `POST /api/llm/recordings/export` → `seed/recordings/*.json`(커밋해서 다른 PC에서도 같은 답 재생).
- MCP 서버(Streamable HTTP): `http://localhost:8090/mcp`. 도구 4개 `search_docs`, `get_energy_usage`, `reserve_facility`(미리보기만, `confirm=true` 거부), `request_defect_repair`(AS 접수 미리보기만, `confirm=true` 거부).
</details>

<details>
<summary><b>3. 폴더 구조</b></summary>

```
seed/docs/      가상 단지 문서 10개 (RAG 대상)
seed/energy/    가상 세대 에너지 사용량 CSV (12개월)
seed/eval/      평가 문항: eval_questions.md(시험 20) · dev_questions.md(검증 22) · dev3_questions.md(가까운 오답 조정 20)
                · dev2_questions.md(2차 검증 20) · holdout_questions.md(블라인드, 사람이 작성)
src/main/java/com/hanmadi/butler/
  core/         범용 코어: ingest · search · llm · assistant · conversation · eval
  domain/       아파트 도메인: complex · energy · reservation · defect
  demo/         데모 초기화, 가로채기 시험 장면
  mcp/          MCP 도구 4개
  common/       데모 기준 시각 등 공통
src/main/resources/db/migration/   Flyway 스키마
docs/           설계 문서, 평가 결과
```
</details>

---

## 🚀 실행 방법 (Windows·Mac 공통)

준비물: Docker Desktop, JDK 17 이상(빌드는 Gradle이 JDK 21을 자동으로 받아 씁니다).

```bash
cp .env.example .env            # Windows PowerShell: Copy-Item .env.example .env
                                # .env의 DB_PASSWORD를 바꿉니다
docker compose up -d            # DB (localhost:55432)
./gradlew downloadModel         # 처음 1회: 임베딩 모델(118MB)을 .cache/models에 받습니다
./gradlew bootRun               # Windows: .\gradlew.bat bootRun  → http://localhost:8090
./gradlew test                  # Testcontainers로 실제 PostgreSQL+pgvector 테스트
./gradlew eval                  # 시험·검증(DEV·DEV3·DEV2)·블라인드 세트 → docs/eval/results-latest.md·csv, README 평가 표 자동 갱신
```

- 저장소는 **영문 경로**에 두세요(예: `C:\dev\hanmadi-butler`). 한글 경로는 네이티브 라이브러리 로딩 문제가 생길 수 있습니다.
- **Windows 사용자 이름이 한글이면** Gradle 작업 데몬이 `ClassNotFoundException: GradleWorkerMain`으로 실패합니다(실측). Gradle 홈을 영문 경로로 한 번만 지정하세요.
  ```powershell
  [Environment]::SetEnvironmentVariable('GRADLE_USER_HOME', 'C:\dev\.gradle-home', 'User')
  ```
  새 터미널부터 적용됩니다. 테스트의 임시 폴더와 Mockito 에이전트는 빌드 설정에서 이미 영문 경로로 돌려 두었습니다.
- 데모 기준 시각은 `2026-11-30(월) 10:00 KST`로 고정되어 있습니다(`app.demo.*`). 영상·평가 재현을 위해서입니다.
- API 키는 환경변수(`.env`의 `ANTHROPIC_API_KEY`)로만 넣습니다. 저장소에 키를 넣지 않습니다.

### 저사양 실행 (Windows 8GB 현장 노트북)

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

#### 12/7 전 Windows 리허설 체크리스트 (1회)

- [ ] `git pull` 후 `.\gradlew.bat bootJar downloadModel`, `.\gradlew.bat --stop`
- [ ] `GRADLE_USER_HOME`이 영문 경로인지 확인(한글 사용자 이름일 때)
- [ ] `.wslconfig` 3GB, 다른 컨테이너 모두 정지, `docker compose -f compose.yaml -f compose.lowmem.yaml up -d`
- [ ] `scripts\run-lowmem.ps1`로 기동, 기동 시간 기록
- [ ] `http://localhost:8090/?video=1`에서 `0` 키: A → B → C → AS 끝까지, 장면 A 첫 질문은 "찾지 못했어요"
- [ ] 작업 관리자에서 java 최대 메모리, 전체 메모리 사용률 기록(목표: 전체 85% 미만, 추정 기준)
- [ ] 녹화 프로그램을 켠 상태로 한 번 더 자동 실행(끊김 여부)
- [ ] 인터넷을 끄고 자동 실행(replay·템플릿만으로 도는지)
- [ ] 앱 종료 후 `.\gradlew.bat eval` 단독 실행, 결과 파일 생성 확인

---

## ✅ 평가와 테스트

<!-- eval-table:start (./gradlew eval이 docs/eval/results-latest.md에서 자동 생성) -->
| 세트 | hit@1 | MRR | 답할지 말지 | 근거 없음 거절 | 답했고 1위가 정답 | 라우팅 | 도구와 다른 숫자 |
|---|---|---|---|---|---|---|---|
| 시험 세트(TEST) | 15/15 | 1.000 | 18/18 | 3/3 | 15/15 | 20/20 | 0 |
| 검증 세트(DEV) | 16/17 | 0.951 | 22/22 | 5/5 | 16/17 | 22/22 | 0 |
| 3차 검증 세트(DEV3, '가까운 오답' 근거 없음 조정용) | 10/10 | 1.000 | 17/20 | 7/10 | 10/10 | 20/20 | 0 |
| 2차 검증 세트(DEV2, 조정 후 재측정) | 12/14 | 0.929 | 16/20 | 4/6 | 10/12 | 20/20 | 0 |
<!-- eval-table:end -->

- 하이브리드(BM25 + 벡터, 동의어 켬) 기준. 표는 `./gradlew eval`이 평가 결과에서 직접 만들고, `ReadmeEvalTableTest`가 이 표와 `docs/eval/results-latest.md`가 같은지 확인해요
- 기준값은 검증 세트(DEV·DEV3)로만 조정하고, 시험 세트는 측정만 해요. DEV2는 조정에 쓰지 않았지만 E11에서 실패 유형을 본 뒤 다시 쟀기 때문에 깨끗한 일반화 수치는 아니에요
- '답했고 1위가 정답'은 답한 문서 문항 중 검색 1위 문서가 정답인 비율이에요(게이트는 통과했지만 엉뚱한 근거를 대는 경우를 드러내요)

- 자세한 표는 <a href="docs/eval/results-latest.md">평가 결과</a>, 조정 이력(E1~E12)은 <a href="docs/eval/experiments.md">실험 기록</a>에 있어요
- 테스트 103개(JUnit 5, 2026-11-27 기준), DB는 H2가 아니라 Testcontainers로 실제 PostgreSQL + pgvector에서 돌려요(EXCLUDE 제약까지 같은 조건)

### 블라인드 평가 (사람이 쓴 질문, AI 미열람)

개발에 쓴 AI가 본 적 없는 질문으로 정확도를 잰다. 시험 세트(20문항)는 설계 중에 AI가 읽었기 때문이다.

1. `seed/eval/holdout_questions.md`의 표에 질문을 한 줄씩 쓴다(형식은 파일 안내 참고: H번호, 질문, 정답 문서 번호 또는 `없음`, 유형).
2. `docker compose up -d` 후 `./gradlew eval`
3. `build/eval/latest/summary.md`의 "블라인드 세트" 표가 점수다. 문항별 결과는 `holdout-detail.md`에 따로 저장되며, 개발 중 AI는 이 두 파일(질문 파일과 상세 결과)을 열지 않는다.

---

## 🗓 사전 제작분 / 기간 중 제작분

대회 안내에 따라 사전 제작분과 해커톤 기간 중 제작분을 구분합니다. 12/7 이전 마지막 커밋에 `pre-hackathon` 태그를 달고, 기간 중 커밋 메시지에는 `[period]`를 붙입니다. GitLab 푸시 이력과 태그가 증빙입니다.

| 구분 | 내용 | 시점 |
|---|---|---|
| 사전 제작 | 가상 데이터, 검색·도구·예약 규칙, 채팅 UI, 평가 러너, LLM 어댑터 | 2026-11-26 ~ 12-06, `pre-hackathon` 태그 |
| 기간 중 제작 | 멘토 피드백 반영, 에너지 해석·확인 카드 개선, 응답 재녹화, 평가 재실행, 시연 영상, 발표 자료 | 2026-12-07 ~ 12-09, 커밋 `[period]` |

## 📌 진행 현황

- [x] 설계 확정 (docs/design.md v1.0)
- [x] 스켈레톤, Docker Compose, Flyway V1 스키마, JPA 엔티티, 스키마·시드 정합성 테스트
- [x] 시드 로더, 청킹, BM25·벡터·하이브리드 검색, 근거 없음 게이트([실험 기록](docs/eval/experiments.md))
- [x] 에너지 도구, 예약 도메인(규칙·확정 트랜잭션), REST API
- [x] 라우터, 템플릿 답변, NumberGuard, 채팅 UI(http://localhost:8090)
- [x] 평가 러너(`./gradlew eval`), 데모 초기화([최신 결과](docs/eval/results-latest.md))
- [x] LLM 어댑터 3모드(live·record·replay), MCP 서버(`http://localhost:8090/mcp`, 도구 4개, 예약·AS 접수 확정 불가)
- [x] 하자 AS 접수, 숫자 출처 칩·사실 검사, 가로채기 시험 장면, '찾지 못했어요' 아래 관련 문서 링크
- [x] 평가 세트 DEV2·DEV3, 실험 E9(구어 동의어)·E11(가까운 오답)·E12·E12b(라우터)

---

<div align="center">
  <sub>SVC Seoul 현대건설 AI 해커톤 · 한마디집사 · 가상 단지·가상 데이터</sub>
</div>
