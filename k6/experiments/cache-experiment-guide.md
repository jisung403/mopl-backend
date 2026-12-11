# 캐시 성능 실험

콘텐츠 상세 조회(`GET /api/contents/{id}`)에서 2단계 캐시(Caffeine L1 + Redis L2)의 효과를 측정한다.
캐시가 없으면 요청 1건당 SELECT 2번(콘텐츠, 태그)이 나간다.

| 비교군 | 환경 변수 | 의미 |
|---|---|---|
| A | `CACHE_ENABLED=false` | 캐시 없음 |
| B | `CACHE_REDIS_ENABLED=false` | L1(Caffeine)만 |
| C | (없음) | L1 + L2 |

| 워크로드 | 의미 |
|---|---|
| `hotkey` | 콘텐츠 1개만 반복 조회 |
| `spread` | 콘텐츠 1,000개 중 무작위 조회 |

요청량은 초당 고정(`constant-arrival-rate`)이다: 워밍업 30초 → low 2분 → high 2분.

## 처음 한 번 준비

1. **DB**: MySQL에 `mopl_exp` 데이터베이스를 만든다 (기존 `mopl` DB는 건드리지 않는다).
   ```sql
   CREATE DATABASE mopl_exp CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
   ```
2. **인프라·모니터링**: 실험 전용 Redis, InfluxDB, Prometheus, Grafana를 띄운다.
   ```powershell
   docker compose -f docker/docker-compose-cache-exp.yaml up -d
   ```
3. **`.env`**: 프로젝트 루트에 `.env.example`을 `.env`로 복사하고 `SEARCH_ENABLED=false`로 바꾼다 (Elasticsearch를 쓰지 않음).
4. **IntelliJ 실행 설정 3개**: `ApiApplication`을 복사해 `API-A`, `API-B`, `API-C`를 만든다.
   - VM options: `-Xms1g -Xmx1g`
   - Environment variables (공통): `SPRING_DATASOURCE_URL=jdbc:mysql://localhost:3306/mopl_exp?rewriteBatchedStatements=true`
   - A에만 `CACHE_ENABLED=false`, B에만 `CACHE_REDIS_ENABLED=false` 추가
5. **스키마와 시드**: `API-C`를 한 번 실행하면 Flyway가 `mopl_exp` 테이블을 만든다. 그다음 Workbench 등에서 `mopl_exp`를 선택하고 실행:
   - `seed/cache-seed.sql`: 콘텐츠 10,000개, 태그 8개 (다시 실행해도 같은 데이터)
   - `seed/mysql-exporter-user.sql`: Grafana MySQL 패널용 계정
   - 지울 때는 `seed/cache-cleanup.sql`
   - 조회 대상 ID 1,000개(`data/content-ids.json`)는 `seed/export-content-ids.sql`로 뽑은 것이다. 시드 ID가 고정이라 다시 뽑을 필요 없다.
6. **로그인 계정**: 사용자 환경 변수 `K6_EMAIL`, `K6_PASSWORD`의 계정이 `mopl_exp`에 가입돼 있으면 건너뛴다. 없으면(DB를 새로 만든 경우) Swagger(http://localhost:8080/swagger-ui/index.html)에서 `POST /api/users`로 그 이메일·비밀번호로 가입한다.

## 실행 전 체크리스트

- [ ] 전원 연결, Windows 전원 모드 "최고 성능"
- [ ] 브라우저(Grafana 탭 제외), Slack 등 다른 앱 종료
- [ ] Grafana http://localhost:3000 (admin/admin) → MOPL / cache-experiment 열기
- [ ] 실행 사이 1~2분 휴식 (CPU 패널이 평소 수준으로 돌아왔는지 확인)

## 1회 실행

1. IntelliJ에서 해당 비교군 설정(`API-A` 등)으로 API 실행 (이미 떠 있으면 재시작)
2. 이전 실행의 Redis 캐시 비우기
   ```powershell
   docker exec mopl-redis-exp redis-cli FLUSHDB
   ```
3. k6 실행 (`R`은 아래 파일럿으로 정한 요청량)
   ```powershell
   k6 run --out influxdb=http://localhost:8086/k6exp -e WORKLOAD=spread -e RATE_LOW=<R의 절반> -e RATE_HIGH=<R> -e RESULT_FILE=k6/experiments/results/A_spread_1.json k6/experiments/cache.js
   ```
4. Grafana 확인 후 캡처
   - **비교군 확인**: 캐시 패널에서 A는 hit가 0, B는 L2 hit가 0이어야 한다. 아니면 설정이 잘못 적용된 것이니 다시 실행
   - 시간 범위를 이번 실행 구간으로 맞추고 대시보드 전체를 `results/A_spread_1.png`로 저장

## 파일럿 (요청량 R 정하기)

A(캐시 없음) × `spread`로 100 → 200 → 300 → 400 → 600 req/s를 차례로 시험한다 (`RATE_LOW`, `RATE_HIGH`를 같은 값으로).
**CPU 70% 미만, 실패율 1% 미만을 지키는 가장 높은 값이 R**이다. 본 실험은 low = R의 절반, high = R.

## 본 실험

비교군 3개 × 워크로드 2개를 각각 2~3번 반복한다. 같은 비교군을 연달아 돌리지 말고 A → B → C 순서를 회차마다 바꾼다 (예: 1회차 A·B·C, 2회차 C·A·B).
