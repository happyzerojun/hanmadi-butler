#!/bin/sh
# MCP 서버를 외부 AI 없이 curl(JSON-RPC)로 확인한다. 앱을 띄운 뒤 실행: sh scripts/mcp-check.sh [list|search|confirm]
# list: 도구 목록 / search: search_docs 호출(출처 포함) / confirm: reserve_facility confirm=true 거부
URL=${MCP_URL:-http://localhost:8090/mcp}
H1='Content-Type: application/json'
H2='Accept: application/json, text/event-stream'
SID=$(curl -s -i -H "$H1" -H "$H2" -X POST "$URL" \
  -d '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18","capabilities":{},"clientInfo":{"name":"curl","version":"1"}}}' \
  | tr -d '\r' | awk -F': ' 'tolower($1)=="mcp-session-id"{print $2}')
curl -s -o /dev/null -H "$H1" -H "$H2" -H "Mcp-Session-Id: $SID" -X POST "$URL" \
  -d '{"jsonrpc":"2.0","method":"notifications/initialized"}'
# 도구 결과(content[].text)가 JSON 문자열이면 풀어서 보여 준다
PRETTY='
import json, sys
d = json.load(sys.stdin)
for c in d.get("result", {}).get("content", []):
    try:
        c["text"] = json.loads(c["text"])
    except Exception:
        pass
print(json.dumps(d, ensure_ascii=False, indent=2))'
call() { curl -s -H "$H1" -H "$H2" -H "Mcp-Session-Id: $SID" -X POST "$URL" -d "$1" | grep '^data:' | sed 's/^data://' | python3 -c "$PRETTY"; }
case "${1:-list}" in
  list) call '{"jsonrpc":"2.0","id":2,"method":"tools/list"}' ;;
  search) call '{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"search_docs","arguments":{"question":"다음 주에 엘리베이터 점검 있어?"}}}' ;;
  confirm) call '{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"reserve_facility","arguments":{"facility":"독서실","date":"2026-12-05","time":"14:00","duration":3,"confirm":true}}}' ;;
esac
