# 저사양 실행(Windows 8GB). Gradle 데몬(약 0.9GB)을 띄우지 않고 jar로 직접 실행한다.
#   처음 1회: .\gradlew.bat bootJar downloadModel ; .\gradlew.bat --stop
#   DB:      docker compose -f compose.yaml -f compose.lowmem.yaml up -d
$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..')
$jar = Get-ChildItem build\libs\*.jar | Where-Object { $_.Name -notlike '*plain*' } | Select-Object -First 1
New-Item -ItemType Directory -Force build\tmp\run-io | Out-Null
java -Xmx768m -XX:MaxMetaspaceSize=192m -XX:+UseSerialGC -Xss512k `
  -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Seoul "-Djava.io.tmpdir=build\tmp\run-io" `
  -jar $jar.FullName @args
