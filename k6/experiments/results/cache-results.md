# 캐시 실험 결과

측정 스크립트가 실행 직후 출력한 내용을 **수정 없이** 그대로 옮겼다. 위쪽 "요약"은 원본을 바탕으로 정리한 표와 해석이고, 아래 회차별 코드 블록이 원본이다.

- 조건: 저부하 200 / 고부하 400 req/s (워밍업 30s → low 2m → high 2m), `p95`·`avg`·`fail`은 high 구간 k6 값
- `SELECT/s`·`redis cmd/s`·`hikari max`는 high 구간 Prometheus 값, `cpu max`는 실행 전체 시스템 CPU 최대
- `hits`는 contents·content-tags 캐시의 실행 구간 증가량, `group`은 비교군 확인 (A: hit 0, B: L2 hit 0, C: L1 hit > 0)
- 실행별 k6 summary JSON은 같은 폴더의 `{비교군}_{워크로드}_{회차}.json` (git 제외)

## 요약

### 실험 조건

| 항목 | 값 |
|---|---|
| 대상 API | `GET /api/contents/{id}` (캐시 없으면 요청당 SELECT 2번: 콘텐츠, 태그) |
| 비교군 | A 캐시 없음 (`CACHE_ENABLED=false`) / B L1만 (`CACHE_REDIS_ENABLED=false`) / C L1+L2 (기본값) |
| 워크로드 | hotkey: 콘텐츠 1개 반복 / spread: 1,000개 무작위 |
| 요청량 | 고정 (`constant-arrival-rate`) 저부하 200 / 고부하 400 req/s. 파일럿에서 캐시 없이도 CPU 70% 미만인 최대값 400으로 결정 |
| 캐시 설정 | L1 Caffeine TTL 30s / L2 Redis TTL 10m (content-tags 24h) |
| 반복 | 비교군 3 × 워크로드 2 × 2회 = 12회. 회차마다 순서 변경 (1회차 A→B→C, 2회차 C→A→B), 실행마다 Redis `FLUSHDB` |
| 환경 | 로컬 노트북 1대 (Ryzen 7 6800U, RAM 16GB). 앱·MySQL·Docker·k6 모두 같은 PC |

### 결과 (고부하 400 req/s 구간, "1회 / 2회")

| 비교군 | 워크로드 | p95 | 평균 | 초당 SELECT | 요청당 SELECT | DB 커넥션 최대 | CPU 최대 | 실패율 |
|---|---|---|---|---|---|---|---|---|
| A 캐시 없음 | hotkey | 8.72 / 10.04ms | 7.65 / 7.77ms | 775 / 788 | 약 1.95 | 2 / 2 | 50 / 52% | 0% |
| B L1만 | hotkey | 4.64 / 5.32ms | 3.56 / 4.06ms | 1 / 1 | 약 0 | 0 / 0 | 35 / 39% | 0% |
| C L1+L2 | hotkey | 4.30 / 5.37ms | 3.42 / 4.26ms | 1 / 1 | 약 0 | 0 / 0 | 34 / 42% | 0% |
| A 캐시 없음 | spread | 8.91 / 10.90ms | 7.72 / 8.20ms | 770 / 769 | 약 1.92 | 2 / 2 | 53 / 59% | 0% |
| B L1만 | spread | 7.45 / 7.54ms | 4.34 / 4.40ms | 61 / 60 | 약 0.15 | 1 / 0 | 50 / 39% | 0% |
| C L1+L2 | spread | 6.92 / 6.97ms | 4.39 / 4.48ms | **1 / 1** | 약 0 | 0 / 0 | 41 / 36% | 0% |

요청당 SELECT = 초당 SELECT ÷ 400.

### 캐시 적중 비율 (spread, 실행 전체)

| 비교군 | L1 hit | L2 hit | miss (DB 조회) |
|---|---|---|---|
| B L1만 (1회 / 2회) | 89.8 / 89.9% | 0 / 0% | 10.2 / 10.1% |
| C L1+L2 (1회 / 2회) | 89.6 / 89.2% | 9.4 / 9.5% | **1.0 / 1.3%** |

hotkey는 B·C 모두 L1 hit 100% (miss는 처음 1번뿐).

### 실험 중 발견한 버그: 태그 캐시의 L2가 동작하지 않음

| C × spread 1회차 | 초당 SELECT | L2 hit | miss | Redis get 오류 | p95 |
|---|---|---|---|---|---|
| 수정 전 | 30 | 7,492 | 9,250 | 7,396 | 8.42ms |
| 수정 후 | **1** | **14,897** | **1,534** | **0** | 6.92ms |

- 처음 측정한 C × spread의 초당 SELECT가 30으로, B(61)의 절반에서 멈췄다. 캐시별로 나눠 보니 `contents`는 L2 hit가 있는데 `content-tags`는 L2 hit 0, Redis get 오류 7,396건.
- 원인: `ContentTagRepositoryImpl`이 `Stream.toList()`로 만든 리스트는 `final` 클래스라, Redis 직렬화 설정(`DefaultTyping.NON_FINAL`)이 타입 정보를 저장하지 않는다. 다시 읽을 때 역직렬화에 실패하고, 이 예외가 miss로 처리돼 매번 DB를 조회했다.
- 수정: `.toList()` → `.collect(Collectors.toList())` (ArrayList). 같은 패턴인 `PlaylistContentRepositoryImpl`도 함께 수정하고 테스트를 추가했다.
- 이 버그는 캐시 hit/miss 지표 덕분에 찾았는데, 그 지표도 원래는 수집되지 않고 있었다 (`CacheMetrics`가 빈으로 등록되지 않음 → `CacheAutoConfig`에서 Import 하도록 수정).

### 해석

1. **DB 부하가 가장 크게 줄었다.** hotkey는 캐시만 켜도 초당 SELECT 775 → 1, DB 커넥션 사용 2 → 0.
2. **L2가 필요한 이유는 spread에서 드러난다.** L1만 쓰면 TTL 30초마다 만료된 항목이 DB로 가서 초당 SELECT가 60건 남는다(miss 10%). L2를 더하면 만료분을 Redis가 받아 초당 1건(miss 1%)까지 줄었다. 남은 miss는 처음 조회하는 콘텐츠뿐이다.
3. **응답시간 차이는 작다.** 평균은 캐시 없음 약 7.7ms → 캐시 약 3.5~4.5ms, p95는 몇 ms 차이다. 실험 데이터 1만 건이 MySQL 메모리에 다 올라가 있어 DB 조회 자체가 빨랐기 때문이다. 이 실험의 주된 근거는 응답시간보다 DB 부하 감소다.
4. **Redis 명령은 모든 비교군에 초당 약 770건의 기준선이 있다** (시청자 수 조회, 토큰 블랙리스트 확인). C에서는 L2 조회가 더해져 830~850건이다. DB 부하가 Redis로 옮겨 간 것이고, Redis 조회는 DB 조회보다 가볍다.
5. 두 회차의 결과가 같은 경향이라 재현된다. A의 p95가 2회차에 약 1~2ms 높았는데, 같은 조건에서도 생기는 편차 범위다.

### 한계

- 로컬 노트북 1대에서 앱·DB·부하 발생기를 함께 돌렸다. 운영 환경의 절대 수치가 아니라 **같은 조건에서 비교군 간 차이**로 봐야 한다.
- CPU 70% 미만인 요청량에서만 측정했다. 최대 처리량(한계 RPS)은 측정하지 않았다.
- 데이터가 메모리에 다 올라가는 크기(1만 건)라, 디스크 I/O가 생기는 큰 데이터에서는 캐시의 응답시간 효과가 더 클 수 있다(측정하지 않음).

## 1회차 (A → B → C)

### A (캐시 없음)
```
A_hotkey_1 | 23:33:02~23:37:32 KST | exit 0 | high p95 8.72ms avg 7.65ms | fail 0.00% | SELECT/s 775 | redis cmd/s 775 | hikari max 2 | cpu max 50% | hits L1 0 L2 0 miss 0 | group ok
A_spread_1 | 23:38:43~23:43:14 KST | exit 0 | high p95 8.91ms avg 7.72ms | fail 0.00% | SELECT/s 770 | redis cmd/s 769 | hikari max 2 | cpu max 53% | hits L1 0 L2 0 miss 0 | group ok
```

### B (L1만)
```
readiness: UP
B_hotkey_1 | 23:46:41~23:51:12 KST | exit 0 | high p95 4.64ms avg 3.56ms | fail 0.00% | SELECT/s 1 | redis cmd/s 775 | hikari max 0 | cpu max 35% | hits L1 0 L2 0 miss 0 | group MISMATCH
B_spread_1 | 23:52:22~23:56:53 KST | exit 0 | high p95 7.45ms avg 4.34ms | fail 0.00% | SELECT/s 61 | redis cmd/s 772 | hikari max 1 | cpu max 50% | hits L1 -155908 L2 0 miss -92 | group MISMATCH
```

> 출력의 `hits`·`group MISMATCH`는 측정 스크립트의 집계 오류다 (실행 직후 앱에서 카운터를 잘못 읽음). 같은 구간을 Prometheus로 다시 계산한 값: B_hotkey_1 L1 155498 L2 0 miss 38, B_spread_1 L1 141844 L2 0 miss 16032 → 비교군 정상. 이후 실행부터는 Prometheus로 집계하도록 스크립트를 고쳤다.

### C (L1+L2) — 버그 수정 전
```
readiness: UP
C_hotkey_1 | 00:01:24~00:05:55 KST | exit 0 | high p95 4.80ms avg 3.57ms | fail 0.00% | SELECT/s 1 | redis cmd/s 770 | hikari max 0 | cpu max 41% | hits L1 157615 L2 8 miss 29 | group ok
C_spread_1 | 00:07:05~00:11:36 KST | exit 0 | high p95 8.42ms avg 4.01ms | fail 0.00% | SELECT/s 30 | redis cmd/s 869 | hikari max 0 | cpu max 46% | hits L1 142294 L2 7492 miss 9250 | group ok
```

> content-tags 캐시가 Redis에서 읽히지 않는 버그(`Stream.toList()` + `DefaultTyping.NON_FINAL`)가 있던 상태의 측정. 결과 JSON은 `C_*_1_before-fix.json`으로 보관.

### C (L1+L2) — 버그 수정 후 재측정
```
readiness: UP
C_hotkey_1 | 00:22:58~00:27:29 KST | exit 0 | high p95 4.30ms avg 3.42ms | fail 0.00% | SELECT/s 1 | redis cmd/s 790 | hikari max 0 | cpu max 34% | hits L1 157126 L2 17 miss 0 | group ok
C_spread_1 | 00:28:40~00:33:10 KST | exit 0 | high p95 6.92ms avg 4.39ms | fail 0.00% | SELECT/s 1 | redis cmd/s 830 | hikari max 0 | cpu max 41% | hits L1 141763 L2 14897 miss 1534 | group ok
redis errors after run:
(none above = 0 errors)
```

## 2회차 (C → A → B)

### C (L1+L2)
```
C_hotkey_2 | 00:34:35~00:39:06 KST | exit 0 | high p95 5.37ms avg 4.26ms | fail 0.00% | SELECT/s 1 | redis cmd/s 780 | hikari max 0 | cpu max 42% | hits L1 159026 L2 22 miss 0 | group ok
C_spread_2 | 00:40:16~00:44:47 KST | exit 0 | high p95 6.97ms avg 4.48ms | fail 0.00% | SELECT/s 1 | redis cmd/s 846 | hikari max 0 | cpu max 36% | hits L1 139738 L2 14824 miss 2008 | group ok
```

### A (캐시 없음)
```
readiness: UP
A_hotkey_2 | 00:47:33~00:52:04 KST | exit 0 | high p95 10.04ms avg 7.77ms | fail 0.00% | SELECT/s 788 | redis cmd/s 790 | hikari max 2 | cpu max 52% | hits L1 0 L2 0 miss 0 | group ok
A_spread_2 | 00:53:15~00:57:45 KST | exit 0 | high p95 10.90ms avg 8.20ms | fail 0.00% | SELECT/s 769 | redis cmd/s 773 | hikari max 2 | cpu max 59% | hits L1 0 L2 0 miss 0 | group ok
```

### B (L1만)
```
readiness: UP
B_hotkey_2 | 01:00:41~01:05:12 KST | exit 0 | high p95 5.32ms avg 4.06ms | fail 0.00% | SELECT/s 1 | redis cmd/s 786 | hikari max 0 | cpu max 39% | hits L1 155709 L2 0 miss 40 | group ok
B_spread_2 | 01:06:22~01:10:53 KST | exit 0 | high p95 7.54ms avg 4.40ms | fail 0.00% | SELECT/s 60 | redis cmd/s 787 | hikari max 0 | cpu max 39% | hits L1 141918 L2 0 miss 15971 | group ok
```
