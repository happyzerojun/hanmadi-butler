#!/bin/sh
# 채팅 API 응답 지연 측정(Mac). 키 없이 기본 모드(app.llm.mode=replay, 녹화 없으면 템플릿 답변)로 돈다.
#  - 평가 문항 20개(seed/eval/eval_questions.md)를 POST /api/chat 으로 문항당 RUNS회 순차 호출, 첫 1회는 워밍업으로 제외
#  - 예약 질의 1개를 같은 방식으로 추가 측정(평가 문항에는 예약 유형이 없다)
#  - 동시 10개 요청 처리량(초당 요청 수)
#  결과: docs/eval/latency.md
#  사용: scripts/bench-latency.sh   (PORT=8091 RUNS=5 CONC_TOTAL=200 으로 바꿀 수 있다)
set -e
cd "$(dirname "$0")/.."
: "${JAVA_HOME:=/opt/homebrew/opt/openjdk@21}"; export JAVA_HOME PATH="$JAVA_HOME/bin:$PATH"
PORT="${PORT:-8090}"
RUNS="${RUNS:-5}"
CONC="${CONC:-10}"
CONC_TOTAL="${CONC_TOTAL:-200}"
BASE="http://localhost:$PORT"
OUT=docs/eval/latency.md
WORK=build/bench; mkdir -p "$WORK"; rm -f "$WORK"/*.tsv

sh ./gradlew bootJar -q
docker compose -f compose.yaml -f compose.lowmem.yaml up -d
if curl -s -o /dev/null "$BASE"; then echo "포트 $PORT를 이미 다른 앱이 쓰고 있습니다. PORT=다른번호 로 다시 실행하세요." >&2; exit 1; fi
LOG="$WORK/app.log"
scripts/run-lowmem.sh --server.port="$PORT" > "$LOG" 2>&1 &
APP=$!
trap 'kill $APP 2>/dev/null || true' EXIT
for i in $(seq 1 90); do grep -q "Started ButlerApplication" "$LOG" && break; sleep 2; done
grep -q "Started ButlerApplication" "$LOG" || { echo "앱 기동 실패: $LOG" >&2; exit 1; }
MODE=$(curl -s "$BASE/api/llm/mode" | python3 -c 'import json,sys; d=json.load(sys.stdin); print(d["mode"].lower() + (", live 가능" if d.get("liveAvailable") else ", live 불가"))')
curl -s -o /dev/null -X POST "$BASE/api/demo/reset"

# 질문 목록: 번호<TAB>유형<TAB>질문
python3 - > "$WORK/questions.tsv" <<'PY'
import re
for line in open("seed/eval/eval_questions.md", encoding="utf-8"):
    m = re.match(r"\|\s*(\d+)\s*\|\s*(.+?)\s*\|\s*(.+?)\s*\|\s*(.+?)\s*\|", line)
    if m:
        print(f"{m.group(1)}\t{m.group(4)}\t{m.group(2)}")
PY
printf 'R1\t예약\t12월 5일 토요일 오후 2시에 독서실 2시간 예약해줘\n' >> "$WORK/questions.tsv"

body() { python3 -c 'import json,sys; print(json.dumps({"message": sys.argv[1]}, ensure_ascii=False))' "$1"; }

# 순차 측정: 번호 유형 회차 http코드 초
while IFS="$(printf '\t')" read -r no type q; do
  b=$(body "$q")
  for r in $(seq 1 "$RUNS"); do
    res=$(curl -s -o /dev/null -w '%{http_code} %{time_total}' -X POST "$BASE/api/chat" \
      -H 'Content-Type: application/json' -d "$b")
    printf '%s\t%s\t%s\t%s\n' "$no" "$type" "$r" "$(echo "$res" | tr ' ' '\t')" >> "$WORK/seq.tsv"
  done
done < "$WORK/questions.tsv"

# 동시 처리량: 문서 질문(1~15)을 돌려 가며 CONC_TOTAL건을 CONC개씩 동시에
awk -F'\t' '$1 ~ /^[0-9]+$/ && $1 <= 15 {print $3}' "$WORK/questions.tsv" > "$WORK/doc_q.txt"
python3 - "$CONC_TOTAL" > "$WORK/conc_bodies.txt" <<'PY'
import json, sys
qs = [l.strip() for l in open("build/bench/doc_q.txt", encoding="utf-8") if l.strip()]
for i in range(int(sys.argv[1])):
    print(json.dumps({"message": qs[i % len(qs)]}, ensure_ascii=False))
PY
T0=$(python3 -c 'import time; print(time.time())')
tr '\n' '\0' < "$WORK/conc_bodies.txt" | xargs -0 -P "$CONC" -I{} \
  curl -s -o /dev/null -w '%{http_code}\t%{time_total}\n' -X POST "$BASE/api/chat" \
  -H 'Content-Type: application/json' -d {} >> "$WORK/conc.tsv"
T1=$(python3 -c 'import time; print(time.time())')

kill $APP; wait $APP 2>/dev/null || true; trap - EXIT

MODEL=$(sysctl -n hw.model 2>/dev/null || echo unknown)
CPU=$(sysctl -n machdep.cpu.brand_string 2>/dev/null || echo unknown)
MEM=$(sysctl -n hw.memsize 2>/dev/null || echo 0)
python3 - "$T0" "$T1" "$MODE" "$MODEL" "$CPU" "$MEM" "$RUNS" "$CONC" "$CONC_TOTAL" > "$OUT" <<'PY'
import sys, datetime, statistics
t0, t1, mode, model, cpu, mem, runs, conc, total = sys.argv[1:]
def pct(xs, p):
    xs = sorted(xs); k = (len(xs) - 1) * p / 100; f = int(k); c = min(f + 1, len(xs) - 1)
    return xs[f] + (xs[c] - xs[f]) * (k - f)
rows = [l.rstrip("\n").split("\t") for l in open("build/bench/seq.tsv", encoding="utf-8")]
bad = [r for r in rows if r[3] != "200"]
ms = lambda rs: [float(r[4]) * 1000 for r in rs if r[2] != "1" and r[3] == "200"]
eval_rows = [r for r in rows if r[0].isdigit()]
allv = ms(eval_rows)
groups = [("문서(규약·규정, 1~5·9~15)", "문서"), ("공지(6~8)", "공지"), ("근거 없음(16~18)", "근거 없음"),
          ("에너지 도구(19~20)", "에너지 도구"), ("예약(추가 1문항, 미리보기까지)", "예약")]
conc_rows = [l.rstrip("\n").split("\t") for l in open("build/bench/conc.tsv", encoding="utf-8")]
conc_ok = [float(r[1]) * 1000 for r in conc_rows if r[0] == "200"]
wall = float(t1) - float(t0)
now = datetime.datetime.now().astimezone().strftime("%Y-%m-%d %H:%M %Z")
p = print
p("# 채팅 API 응답 지연 측정\n")
p("`scripts/bench-latency.sh`로 측정했다. 가상 단지·가상 데이터 기준이다.\n")
p("| 항목 | 값 |\n|---|---|")
p(f"| 측정 일시 | {now} |")
p(f"| 기기 | {model} ({cpu}), 메모리 {int(mem) / 2**30:.0f}GB |")
p("| 앱 메모리 설정 | `scripts/run-lowmem.sh`: -Xmx768m, MaxMetaspace 192m, SerialGC |")
p("| DB | Docker PostgreSQL + pgvector, `compose.lowmem.yaml`(512MB, shared_buffers 64MB) |")
p(f"| LLM 모드 | `{mode}` (API 키 없음. 녹화가 없는 질문은 템플릿 답변이라 모델 호출 시간은 들어 있지 않다) |")
p(f"| 방법 | `POST /api/chat`, 문항마다 {runs}회 순차 호출하고 첫 1회는 워밍업으로 뺀다. `curl -w %{{time_total}}` |")
p(f"| 표본 | 평가 20문항 × {int(runs) - 1}회 = {len(allv)}건, 오류 응답 {len(bad)}건 |\n")
p("## 전체(평가 20문항)\n")
p("| p50 (ms) | p95 (ms) | max (ms) |\n|---|---|---|")
p(f"| {pct(allv, 50):.0f} | {pct(allv, 95):.0f} | {max(allv):.0f} |\n")
p("## 유형별\n")
p("| 유형 | 표본 | p50 (ms) | p95 (ms) | max (ms) |\n|---|---|---|---|---|")
for label, key in groups:
    v = ms([r for r in rows if r[1] == key])
    if v:
        p(f"| {label} | {len(v)} | {pct(v, 50):.0f} | {pct(v, 95):.0f} | {max(v):.0f} |")
p("\n## 동시 요청 처리량\n")
p(f"문서 질문 15개를 돌려 가며 {total}건을 동시 {conc}개씩 보냈다(`xargs -P {conc}`).\n")
p("| 동시 수 | 요청 | 성공 | 걸린 시간 (s) | 처리량 (req/s) | p50 (ms) | p95 (ms) |\n|---|---|---|---|---|---|---|")
p(f"| {conc} | {len(conc_rows)} | {len(conc_ok)} | {wall:.1f} | {len(conc_ok) / wall:.1f} | {pct(conc_ok, 50):.0f} | {pct(conc_ok, 95):.0f} |\n")
slow = [r for r in eval_rows if r[2] != "1" and r[3] == "200" and float(r[4]) > 0.5]
if slow:
    p("0.5초를 넘은 순차 요청: " + ", ".join(f"{r[0]}번 {r[2]}회차 {float(r[4]) * 1000:.0f}ms" for r in slow)
      + ". 같은 문항의 다른 회차는 빨라 JIT·GC 같은 일시 지연으로 본다(추정).\n")
p("live 모드(실제 모델 호출)에서는 여기에 모델 응답 시간이 더해진다. 이 표는 검색·도구·규칙 경로의 서버 지연이다.")
PY
cat "$OUT"
