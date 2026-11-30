#!/bin/sh
# 12/2 API 키 수령 후 한 번에 녹화한다(Mac). 키는 환경변수로만 넣는다: export ANTHROPIC_API_KEY=...
#  1) 앱을 record 모드로 띄워 영상 장면(A→B→C→AS)을 자동 실행 → 녹화본 내보내기
#  2) 평가 문항(TEST·DEV·DEV2·DEV3)을 record 모드로 실행 → 녹화본 내보내기 + 평가표(모델 답 실측 열) 갱신
#  3) git diff seed/recordings docs/eval 를 확인하고 커밋한다(키는 녹화본에 들어가지 않는다)
set -e
cd "$(dirname "$0")/.."
if [ -z "$ANTHROPIC_API_KEY" ] && ! grep -q '^ANTHROPIC_API_KEY=.\+' .env 2>/dev/null; then
  echo "ANTHROPIC_API_KEY가 없습니다(.env 또는 환경변수)." >&2; exit 1
fi
: "${JAVA_HOME:=/opt/homebrew/opt/openjdk@21}"; export JAVA_HOME PATH="$JAVA_HOME/bin:$PATH"
sh ./gradlew bootJar -q
docker compose -f compose.yaml -f compose.lowmem.yaml up -d
PORT="${PORT:-8090}"   # 8090을 다른 앱이 쓰고 있으면 PORT=8091 처럼 바꾼다
if curl -s -o /dev/null "http://localhost:$PORT"; then echo "포트 $PORT를 이미 다른 앱이 쓰고 있습니다. PORT=다른번호 로 다시 실행하세요." >&2; exit 1; fi
LOG=build/record-app.log
scripts/run-lowmem.sh --app.llm.mode=record --server.port="$PORT" > "$LOG" 2>&1 &
APP=$!
trap 'kill $APP 2>/dev/null || true' EXIT
for i in $(seq 1 60); do grep -q "Started ButlerApplication" "$LOG" && break; sleep 2; done
(cd scripts/record && [ -d node_modules ] || npm install --silent)
node scripts/record/run-scenes.js "http://localhost:$PORT"
curl -s -X POST "http://localhost:$PORT/api/llm/recordings/export"; echo
kill $APP; wait $APP 2>/dev/null || true; trap - EXIT
sh ./gradlew eval -Pllm=record
echo "녹화 완료. git status seed/recordings docs/eval 로 확인 후 커밋하세요."
