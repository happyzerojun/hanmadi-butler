#!/bin/sh
# 저사양 실행(Mac/Linux). Gradle 데몬(약 0.9GB)을 띄우지 않고 jar로 직접 실행한다.
#   처음 1회: ./gradlew bootJar downloadModel && ./gradlew --stop
#   DB:      docker compose -f compose.yaml -f compose.lowmem.yaml up -d
set -e
cd "$(dirname "$0")/.."
JAR=$(ls build/libs/*.jar | grep -v plain | head -1)
mkdir -p build/tmp/run-io
exec java -Xmx768m -XX:MaxMetaspaceSize=192m -XX:+UseSerialGC -Xss512k \
  -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Seoul -Djava.io.tmpdir=build/tmp/run-io \
  -jar "$JAR" "$@"
