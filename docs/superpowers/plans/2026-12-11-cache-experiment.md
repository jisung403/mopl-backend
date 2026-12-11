# 캐시 실험 구현 계획

> 상태: **완료** (2026-12-12). 결과는 `k6/experiments/results/cache-results.md`, 해석은 Notion 설계 페이지 9장.

**Goal:** 같은 jar에서 설정만 바꿔 캐시 없음 / L1만 / L1+L2를 비교하는 k6 실험 환경을 만들고, 측정 결과와 Grafana 캡처를 남긴다.

**Architecture:** `mopl.cache.enabled` 토글로 `NoOpCacheManager`를 선택해 "캐시 없음"을 만든다. 실험 데이터는 시드 SQL로 넣고, k6는 `constant-arrival-rate`로 요청량을 고정하며 결과를 InfluxDB(그래프)와 summary JSON(숫자)으로 남긴다. 실행은 IntelliJ 실행 설정 + k6 명령으로 손으로 한다 (절차: `k6/experiments/cache-experiment-guide.md`).

**Tech Stack:** Java 21 / Spring Boot, Caffeine + Redis(`TwoLevelCacheManager`), k6 v1.5(InfluxDBv1 output), InfluxDB 1.8, Prometheus, Grafana 11, mysqld-exporter, 로컬 MySQL 8

**Spec:** Notion "캐시 실험 설계 (확정안)" — https://app.notion.com/p/433cbdc7761181f48881d1b85c474548

## Global Constraints

- 비교군 3개: A `CACHE_ENABLED=false` / B `CACHE_REDIS_ENABLED=false` / C 기본값. **세 비교군은 같은 코드**로 실행하고 환경 변수만 바꾼다.
- 대상 API: `GET /api/contents/{contentId}` 하나. `STORAGE_TYPE=local`(기본값) 유지.
- 데이터: 별도 DB `mopl_exp`에 실험용 콘텐츠 10,000개(+콘텐츠당 태그 2~3개), 조회 대상 1,000개. 기존 `mopl` DB는 건드리지 않는다.
- 워크로드 2종: `hotkey`(1개 반복), `spread`(1,000개 무작위).
- 부하: `constant-arrival-rate`, 워밍업 30s(결과 제외) → 저부하 2m → 고부하 2m. 요청량은 파일럿으로 결정. 기준: 캐시 없음에서도 시스템 CPU 70% 미만.
- 실패 기준: 워밍업 제외 `http_req_failed` rate < 1%. 넘으면 그 실행은 무효.
- 반복: 비교군 3 × 워크로드 2 × **2회**(12회). 회차마다 비교군 순서를 바꾼다(1회차 A→B→C, 2회차 C→A→B). 비교군마다 앱 재시작, 실행마다 Redis `FLUSHDB` + 1분 휴식.
- 숫자 결과: p95·평균·실패율은 k6 결과 JSON(고부하 구간), 초당 SELECT·Redis 명령·DB 커넥션·CPU·캐시 hit/miss는 Prometheus 쿼리(쿼리는 실행 가이드 "숫자를 뽑은 방법").
- Grafana를 주요 근거로 쓴다. 캡처 파일명 `{비교군}_{워크로드}_{회차}.png`, 시각은 KST.
- 실험용 인프라·모니터링은 `docker/docker-compose-cache-exp.yaml`로 따로 띄운다. 기존 모니터링 볼륨(지난 실험 원본)은 건드리지 않는다.
- 커밋·PR은 사람이 직접 한다.

## Review Focus

1. **로그인 실패** — setup에서 로그인이 실패하면 모든 요청이 401이 된다. → `auth.js`가 `fail()`로 즉시 멈춤 (틀린 비밀번호로 확인: 본 요청 0건).
2. **존재하지 않는 ID** — 지난 실험의 400 대량 발생 원인. → 시드 ID가 고정이고 `content-ids.json` 1,000개 모두 DB에 존재 (스모크 실패율 0 확인).
3. **이전 실행의 캐시 잔존** — Redis에 남은 L2 값 때문에 C가 유리해짐. → 실행마다 `FLUSHDB`.
4. **비교군 설정이 적용 안 됨** — 환경 변수 오타로 A인데 캐시가 켜진 경우. → Grafana 캐시 패널에서 A는 hit 0, B는 L2 hit 0인지 실행마다 확인.
5. **PC 포화** — 고부하 단계에서 CPU 70% 초과. → Grafana CPU 패널로 확인, 넘으면 무효.

---

## 완료된 구현

| Task | 결과물 | 확인 |
|---|---|---|
| 1. 캐시 끄는 토글 | `CacheProperties.enabled`(기본 true), `CacheConfig`에서 false면 `NoOpCacheManager`, `cache.yaml`의 `CACHE_ENABLED` | `CacheConfigTest` |
| (발견) CacheMetrics 미등록 버그 | `CacheAutoConfig`에서 `CacheMetrics` Import. 원래 api 앱 스캔 범위(`com.mopl.api`) 밖이라 `mopl_cache_*` 지표가 한 번도 수집되지 않았음 | `CacheAutoConfigTest` |
| 2. 실험 데이터 | `k6/experiments/seed/*.sql`(시드·삭제·ID 추출·exporter 계정), `data/content-ids.json` | 콘텐츠 10,000 / 태그 연결 23,333 / ID 1,000 |
| 3. k6 스크립트 | `k6/experiments/cache.js`, `lib/auth.js` | 스모크: checks 100%, 실패율 0 |
| 4. 모니터링 | `docker/docker-compose-cache-exp.yaml`, `docker/cache-exp/`(Prometheus 5초 수집, Grafana 대시보드 `MOPL / cache-experiment` 패널 7개) | 패널 7개 모두 데이터 표시 |
| 5. 실행 가이드 | `k6/experiments/cache-experiment-guide.md` | 짧은 실행에서 요청당 SELECT: A 2.02, C(hotkey) 0.03 |
| (발견) 태그 캐시 L2 역직렬화 실패 버그 | `ContentTagRepositoryImpl`, `PlaylistContentRepositoryImpl`의 `.toList()` → `Collectors.toList()`. `Stream.toList()`의 final 리스트는 `DefaultTyping.NON_FINAL`이 타입 정보를 안 남겨 Redis에서 다시 읽지 못했음 | "ArrayList로 반환한다" 테스트, 수정 후 Redis get 오류 0 |

참고: Gradle은 JDK 21로 실행해야 한다 (기본 JDK 25에서는 `:core:domain:compileJava`가 깨짐).

---

### Task 6: 파일럿 — 요청량 결정 ✅

- A × spread, `RATE_LOW=RATE_HIGH`로 100 → 200 → 300 → 400 → 600 req/s 각 1회 (2026-12-11 22:58 ~ 23:26 KST)
- 시스템 CPU 최대 22 / 34 / 40 / 48 / 75%, 실패 0% → **R = 400** (600은 마지막 1분 75%로 기준 초과)
- 본 실험 요청량: 저부하 200 / 고부하 400 req/s

---

### Task 7: 본 실험 + 결과 정리 ✅

- 12회 실행 (2026-12-11 23:33 ~ 2026-12-12 01:11 KST), 모두 실패 0%, CPU 최대 59% 이하, 비교군 확인 정상
- 1회차 C에서 태그 캐시 L2 버그 발견 → 수정 후 C 1회차 재측정 (수정 전 결과는 `before-fix`로 보관)
- 결과: `k6/experiments/results/cache-results.md` (측정 출력 원본 + 결과표·해석·한계)
- Grafana 데이터 볼륨 백업: `C:\Users\jisung\Desktop\mopl-k6-backup\cache-exp_*-2026-12-12.tgz`

#### 남은 일

- [ ] Grafana 캡처 (시각 목록은 Notion 설계 페이지 9장 "Grafana 캡처") → `k6/experiments/results/*.png`
- [ ] `perf/cache-experiment` 브랜치를 본인 레포(jisung403/mopl-backend)에 PR. 본문: 목적 → 비교군 → 방법 → 결과표 → 발견한 버그 2건 → 한계
