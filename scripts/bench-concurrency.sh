#!/bin/sh
# 동시 요청 지연 측정(Mac). 앱을 저사양 설정(run-lowmem.sh와 같은 JVM 옵션)으로 띄우고
# 문서 질문(평가 1~15번)을 동시 1/5/10/20개로 TOTAL건씩 REPEAT회 보내 회차별 결과를 남긴다.
# 부하 생성은 scripts/LoadGen.java(JDK HttpClient, 닫힌 루프).
#  사용: LABEL=baseline scripts/bench-concurrency.sh [앱 인자...]
#  바꿀 수 있는 값: PORT(8091) TOTAL(200) REPEAT(3) LEVELS("1 5 10 20")
#                   JVM_OPTS(기본 run-lowmem.sh와 같음) EXTRA_JVM(JVM_OPTS 뒤에 덧붙임) NO_BUILD=1
#                   JAR(다른 jar 비교, NO_BUILD=1과 함께)
#  결과: build/bench/conc-$LABEL.txt (줄마다: label conc total ok wall_s rps p50 p95 p99)
set -e
cd "$(dirname "$0")/.."
: "${JAVA_HOME:=/opt/homebrew/opt/openjdk@21}"; export JAVA_HOME PATH="$JAVA_HOME/bin:$PATH"
PORT="${PORT:-8091}"
TOTAL="${TOTAL:-200}"
REPEAT="${REPEAT:-3}"
LEVELS="${LEVELS:-1 5 10 20}"
LABEL="${LABEL:-run}"
: "${JVM_OPTS:=-Xmx768m -XX:MaxMetaspaceSize=192m -XX:+UseSerialGC -Xss512k}"
BASE="http://localhost:$PORT"
WORK=build/bench; mkdir -p "$WORK" build/tmp/run-io
OUT="$WORK/conc-$LABEL.txt"; : > "$OUT"

[ -n "$NO_BUILD" ] || sh ./gradlew bootJar -q
docker compose -f compose.yaml -f compose.lowmem.yaml up -d >/dev/null 2>&1
if curl -s -o /dev/null "$BASE"; then echo "포트 $PORT 사용 중" >&2; exit 1; fi
JAR=${JAR:-$(ls build/libs/*.jar | grep -v plain | head -1)}
LOG="$WORK/app-$LABEL.log"
# shellcheck disable=SC2086
java $JVM_OPTS $EXTRA_JVM -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Seoul -Djava.io.tmpdir=build/tmp/run-io \
  -jar "$JAR" --server.port="$PORT" "$@" > "$LOG" 2>&1 &
APP=$!
echo "$APP" > "$WORK/app.pid"
trap 'kill $APP 2>/dev/null || true' EXIT
for i in $(seq 1 90); do grep -q "Started ButlerApplication" "$LOG" && break; sleep 2; done
grep -q "Started ButlerApplication" "$LOG" || { echo "앱 기동 실패: $LOG" >&2; exit 1; }
sleep 4 # 기동 워밍업 대기

python3 - > "$WORK/doc_bodies.txt" <<'PY'
import json, re
for line in open("seed/eval/eval_questions.md", encoding="utf-8"):
    m = re.match(r"\|\s*(\d+)\s*\|\s*(.+?)\s*\|", line)
    if m and int(m.group(1)) <= 15:
        print(json.dumps({"message": m.group(2)}, ensure_ascii=False))
PY

# 워밍업: JIT·커넥션 풀·모델 로드. 측정에서 뺀다.
java scripts/LoadGen.java "$BASE/api/chat" "$WORK/doc_bodies.txt" 10 300 15 > /dev/null
for r in $(seq 1 "$REPEAT"); do
  for c in $LEVELS; do
    line=$(java scripts/LoadGen.java "$BASE/api/chat" "$WORK/doc_bodies.txt" "$c" "$TOTAL")
    echo "$LABEL $line" | tee -a "$OUT"
  done
done
[ -n "$KEEP" ] && { trap - EXIT; echo "앱 계속 실행 중 pid=$APP"; exit 0; }
kill $APP; wait $APP 2>/dev/null || true; trap - EXIT

# 동시 수별 중앙값(회차 3개의 중앙값)
python3 - "$OUT" <<'PY'
import sys, statistics as st, collections
rows = collections.defaultdict(list)
for l in open(sys.argv[1]):
    f = l.split()
    rows[int(f[1])].append([float(x) for x in f[4:]])
print("conc  rps  p50  p95  p99  (중앙값, 회차 %d)" % len(next(iter(rows.values()))))
for c in sorted(rows):
    m = [st.median(col) for col in zip(*rows[c])]
    print(f"{c:4d} {m[1]:6.1f} {m[2]:5.0f} {m[3]:5.0f} {m[4]:5.0f}")
PY
