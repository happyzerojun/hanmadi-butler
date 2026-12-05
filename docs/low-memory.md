# 저사양(RAM 8GB) 실행

8GB 노트북, Docker(WSL) 메모리 3GB 제한을 기준으로 맞춘 실행법이에요. 맥에서 같은 제한(DB 컨테이너 512MB, 앱 힙 768MB)으로 전 장면 자동 실행과 평가를 끝까지 돌려 확인했어요(2026-11-27).

| 구성 요소 | 최대 메모리(실측, Mac) | 비고 |
|---|---|---|
| 앱 (jar 직접 실행, 힙 768MB) | 약 1.06GB | 힙 + 임베딩 모델(ONNX int8) 네이티브 메모리 |
| DB 컨테이너 (512MB 제한) | 약 56MB | 문서가 작아 여유가 큼 |
| 평가 `gradlew eval` | 약 1.0GB | 앱과 동시에 돌리지 않음 |
| Gradle 데몬 | 약 0.86GB | 저사양에서는 띄우지 않음(아래 jar 실행) |

Windows 수치는 Mac 실측에서 옮긴 추정이에요.

```bash
./gradlew bootJar downloadModel && ./gradlew --stop      # 처음 1회
docker compose -f compose.yaml -f compose.lowmem.yaml up -d
sh scripts/run-lowmem.sh                                  # Windows: scripts\run-lowmem.ps1
```

- 개발 중 Gradle로 띄울 때는 `./gradlew bootRun -PlowMem`.
- 테스트(Testcontainers DB가 하나 더 뜸)와 앱 실행을 동시에 하지 않아요.

## Windows 주의

- 저장소는 영문 경로에 두세요(예: `C:\dev\hanmadi-butler`). 한글 경로는 네이티브 라이브러리 로딩 문제가 생길 수 있어요.
- Windows 사용자 이름이 한글이면 Gradle 작업 데몬이 `ClassNotFoundException: GradleWorkerMain`으로 실패해요(실측). Gradle 홈을 영문 경로로 지정하세요.
  ```powershell
  [Environment]::SetEnvironmentVariable('GRADLE_USER_HOME', 'C:\dev\.gradle-home', 'User')
  ```
- `%UserProfile%\.wslconfig` 예시: `[wsl2]` 아래 `memory=3GB`.
