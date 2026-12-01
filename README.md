[![codecov](https://codecov.io/gh/sb05-part4-team1/mopl-backend/graph/badge.svg)](https://codecov.io/gh/sb05-part4-team1/mopl-backend)
[![Test](https://github.com/sb05-part4-team1/mopl-backend/actions/workflows/test.yaml/badge.svg)](https://github.com/sb05-part4-team1/mopl-backend/actions/workflows/test.yaml)

# 🎬 모두의 플리 (Mopl) - 함께 보고 이야기하는 콘텐츠 큐레이션 서비스

<img src="./applications/api/src/main/resources/static/favicon.svg" alt="Mopl Logo" width="48" height="48">

> 이 저장소는 5인 팀 프로젝트 [원본 저장소](https://github.com/sb05-part4-team1/mopl-backend)를 포크해 **팀원 박지성의 포트폴리오용으로 정리**한 것입니다. 원본의 코드와 기록은 그대로 두었습니다.
>
> 프로젝트 기간: 2025.12.18 ~ 2026.01.29 · 현재 서비스는 운영하지 않습니다. 동작은 아래 시연 영상과 로컬 실행으로 확인할 수 있습니다.

### 내 역할 (박지성 · 팀원)

- **리뷰 도메인** API 구현 (등록 · 수정 · 삭제, 작성자 권한 검증)
- **플레이리스트 도메인** API 구현 (생성 · 수정 · 삭제 · 단건 조회, 콘텐츠 추가/삭제, 구독/구독 취소)
- **시청 세션 조회 API**: 사용자별 · 콘텐츠별 시청 세션 조회 API 구현, 시청 세션 저장소를 인메모리에서 Redis(Sorted Set)로 전환하고 커서 기반 목록 조회 구현
- **모니터링 · 부하 테스트 환경**: Prometheus · Grafana · InfluxDB · Redis exporter 구성, WebSocket · Batch 서버 지표 수집, k6 테스트 스크립트

자세한 내용은 [내 담당 기능](#-내-담당-기능)에 있습니다.

### 시연 영상

https://github.com/user-attachments/assets/cd0a0612-712e-426c-9ed5-ff63067db4c8

---

# 🔍 프로젝트 개요

모두의 플리(Mopl)는 영화 · 드라마 · 스포츠 콘텐츠를 **플레이리스트로 큐레이팅해 공유**하고, **실시간 같이 보기**와 DM 같은 소셜 기능으로 콘텐츠 경험을 나누는 서비스입니다.

- **프로젝트 기간**: 2025.12.18 ~ 2026.01.29 (6주)
- **주요 특징**
    - 멀티 모듈 구조: 실행 애플리케이션(API · WebSocket · SSE · Worker · Batch)과 도메인 · 인프라 모듈 분리
    - WebSocket(STOMP) 기반 실시간 같이 보기 채팅과 DM, SSE 기반 알림
    - Kafka + Outbox 테이블을 이용한 비동기 알림 처리 (Worker 서버)
    - Spring Batch로 외부 API(TMDB, TheSportsDB) 콘텐츠 수집, Elasticsearch 동기화, 데이터 정리
    - Prometheus · Grafana · Zipkin · OpenSearch 기반 모니터링과 로그 수집

---

# 👥 팀원 소개

| 팀장 | 팀원 | 팀원 | 팀원 | 팀원 |
| --- | --- | --- | --- | --- |
| <img src="https://avatars.githubusercontent.com/u/175543644?v=4" width="120" /> | <img src="https://avatars.githubusercontent.com/u/217873189?v=4" width="120" /> | <img src="https://avatars.githubusercontent.com/u/129351969?v=4" width="120" /> | <img src="https://avatars.githubusercontent.com/u/142771763?v=4" width="120" /> | <img src="https://avatars.githubusercontent.com/u/217686834?v=4" width="120" /> |
| [**박지석**](https://github.com/commicat2) | [**김수연**](https://github.com/sooyeonz) | [**류승민**](https://github.com/bustam00) | [**박지성**](https://github.com/jisung403) | [**임재혁**](https://github.com/JaehyeokLim) |

---

# 📌 주요 기능

| 영역 | 기능 |
| --- | --- |
| 인증 · 사용자 | 회원가입 · 로그인 · 소셜 로그인(Google, Kakao) · 토큰 재발급 · 비밀번호 초기화 · 프로필 수정 · 권한 변경 · 계정 잠금 |
| 콘텐츠 | 등록 · 수정 · 삭제 · 목록/상세 조회 · Elasticsearch 검색 |
| 리뷰 | 등록 · 수정 · 삭제 · 목록 조회 |
| 플레이리스트 | 생성 · 수정 · 삭제 · 목록/상세 조회 · 콘텐츠 추가/삭제 · 구독/구독 취소 |
| 같이 보기 | 콘텐츠별 · 사용자별 시청 세션 조회 · 실시간 채팅(WebSocket) |
| 소셜 | 팔로우 · 1:1 대화(DM) · 읽음 처리 |
| 알림 | 실시간 알림(SSE) · 목록 조회 · 삭제 |
| 배치 | TMDB · TheSportsDB 콘텐츠 수집 · Elasticsearch 동기화 · 삭제 데이터 정리 |

> API 문서(Swagger): 운영 서버가 없으므로 아래 '로컬 실행 방법'대로 API 서버를 실행한 뒤 `http://localhost:8080/swagger-ui/index.html` 에서 확인할 수 있습니다.

---

# 🧩 내 담당 기능

### 리뷰

- 리뷰 등록 · 수정 · 삭제 API (Controller → Facade → Domain Service → Repository 계층 구현)
- 작성자만 수정 · 삭제할 수 있도록 권한 검증, 리뷰 전용 예외(`ReviewNotFound`, `ReviewForbidden` 등) 정의
- Spring Security 적용 이후 인증 사용자 기준으로 리팩토링, 공통 `UserModel` · `ContentModel` 적용
- 도메인 모델 · 서비스 · 매퍼 · 퍼사드 · 컨트롤러 단위 테스트 작성

### 플레이리스트

- 플레이리스트 생성 · 수정 · 삭제 · 단건 조회 API (이후 목록/상세 조회는 팀장이 확장)
- 플레이리스트에 콘텐츠 추가 · 삭제 API (중복 추가 방지)
- 플레이리스트 구독 · 구독 취소 API (`PlaylistSubscriptionService`)

### 시청 세션 조회

- 특정 사용자의 시청 세션 조회 API, 특정 콘텐츠의 시청 세션 목록 조회 API (처음에는 인메모리 저장소로 구현)
- 시청 세션 저장소를 Redis로 전환: WebSocket 서버가 세션을 저장할 때 콘텐츠별 Redis Sorted Set(score = 생성 시각)에 함께 기록
- Sorted Set에서 시청 세션을 읽어 `cursor + idAfter` 커서 페이지네이션과 정렬(오름차순/내림차순)을 적용하는 `RedisWatchingSessionQueryRepositoryImpl` 구현, Redis 키를 `WatchingSessionRedisKeys`로 모아 관리
- WebSocket 연결 · 채팅과 Redis · 캐시 기본 설정은 김수연님 작업입니다.

### 모니터링 · 부하 테스트

- docker-compose로 Prometheus · Grafana를 처음 구성하고, 이후 k6 결과 저장용 InfluxDB와 Redis exporter 추가
- 모든 서버 지표에 애플리케이션 이름 · 프로필 공통 태그를 붙이는 `MonitoringAutoConfiguration` 작성
- WebSocket 서버 지표(활성 연결 수, 수신/발신 메시지 수)를 Micrometer로 수집
- Batch 서버에 Actuator · Prometheus 메트릭 노출 설정을 추가하고, Prometheus 수집 대상에 API · WebSocket · Batch · Redis 등록
- k6 부하 테스트 스크립트 작성
- 모니터링 구성과 k6 스크립트는 이후 팀장이 `docker/monitoring/`으로 재구성했습니다. (InfluxDB는 이때 빠졌습니다.)

---

# ⚙️ 기술 스택

### Backend

<div>
  <img src="https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white">
  <img src="https://img.shields.io/badge/Spring_Boot-3.3.3-6DB33F?logo=springboot&logoColor=white">
  <img src="https://img.shields.io/badge/Spring_Batch-5.x-6DB33F?logo=spring&logoColor=white">
  <img src="https://img.shields.io/badge/Spring_Security-6.x-6DB33F?logo=springsecurity&logoColor=white">
  <img src="https://img.shields.io/badge/Gradle-8.12-02303A?logo=gradle&logoColor=white">
</div>

### Database & Cache

<div>
  <img src="https://img.shields.io/badge/MySQL-8.0-4479A1?logo=mysql&logoColor=white">
  <img src="https://img.shields.io/badge/Redis-7.x-DC382D?logo=redis&logoColor=white">
  <img src="https://img.shields.io/badge/Elasticsearch-8.x-005571?logo=elasticsearch&logoColor=white">
</div>

### Messaging & Realtime

<div>
  <img src="https://img.shields.io/badge/Apache_Kafka-3.x-231F20?logo=apachekafka&logoColor=white">
  <img src="https://img.shields.io/badge/WebSocket-STOMP-010101?logo=websocket&logoColor=white">
  <img src="https://img.shields.io/badge/SSE-Server_Sent_Events-FF6600?logo=html5&logoColor=white">
</div>

### Monitoring & Logging

<div>
  <img src="https://img.shields.io/badge/Prometheus-E6522C?logo=prometheus&logoColor=white">
  <img src="https://img.shields.io/badge/Grafana-F46800?logo=grafana&logoColor=white">
  <img src="https://img.shields.io/badge/Zipkin-FE7139?logo=zipkin&logoColor=white">
  <img src="https://img.shields.io/badge/OpenSearch-005EB8?logo=opensearch&logoColor=white">
</div>

### Infrastructure & DevOps

<div>
  <img src="https://img.shields.io/badge/Docker-2496ED?logo=docker&logoColor=white">
  <img src="https://img.shields.io/badge/AWS_S3-569A31?logo=amazons3&logoColor=white">
  <img src="https://img.shields.io/badge/GitHub_Actions-2088FF?logo=githubactions&logoColor=white">
</div>

### Testing

<div>
  <img src="https://img.shields.io/badge/JUnit5-25A162?logo=junit5&logoColor=white">
  <img src="https://img.shields.io/badge/Mockito-78A641?logo=mockito&logoColor=white">
  <img src="https://img.shields.io/badge/k6-7D64FF?logo=k6&logoColor=white">
</div>

---

# 🖥️ 시스템 아키텍처

![시스템 아키텍처](./docs/images/architecture.png)

- 실행 애플리케이션을 API · WebSocket · SSE · Worker · Batch 다섯 개로 나누었습니다.
- 위 그림은 발표 시점의 AWS 배포 설계입니다. 현재는 서비스를 운영하지 않습니다.

---

# 📚 ERD

![ERD](./docs/images/erd.png)

- 발표 시점 기준입니다. 이후 코드에서 `WatchingSession`은 Redis에, `ContentDocument`는 Elasticsearch에 저장하며, 콘텐츠 삭제 기록용 `content_deletion_logs` 테이블이 추가되었습니다.

---

# 📁 프로젝트 구조

```text
mopl-backend/
├── applications/           # 실행 가능한 애플리케이션
│   ├── api/               # REST API 서버
│   ├── batch/             # Spring Batch 작업
│   ├── sse/               # Server-Sent Events 서버
│   ├── websocket/         # WebSocket 서버
│   └── worker/            # Kafka Consumer 워커
│
├── core/
│   └── domain/            # 도메인 모델 및 서비스
│
├── infrastructure/        # 외부 시스템 연동
│   ├── cache/             # 캐시 추상화
│   ├── jpa/               # JPA 엔티티 및 레포지토리
│   ├── kafka/             # Kafka Producer/Consumer
│   ├── mail/              # 이메일 발송
│   ├── openapi/           # Swagger/OpenAPI
│   ├── redis/             # Redis 연동
│   ├── search/            # Elasticsearch 연동
│   ├── security/          # Spring Security
│   └── storage/           # 파일 스토리지 (S3)
│
└── shared/                # 공통 모듈
    ├── dto/               # 공유 DTO
    ├── jackson/           # JSON 직렬화 설정
    ├── logging/           # 로깅 설정
    └── monitoring/        # 메트릭/트레이싱
```

### 도메인 모델

| 도메인             | 설명           |
|-----------------|--------------|
| User            | 사용자 계정 및 프로필 |
| Content         | 영상/콘텐츠 정보    |
| Playlist        | 플레이리스트 및 구독  |
| Review          | 콘텐츠 리뷰       |
| WatchingSession | 실시간 같이 보기 세션 |
| Follow          | 팔로우 관계       |
| Notification    | 알림           |
| Conversation    | 1:1 대화       |
| Tag/Genre       | 태그 및 장르 분류   |

---

# ▶️ 로컬 실행 방법

### 사전 요구사항

- Java 21
- Docker & Docker Compose
- Gradle 8.12+

### 인프라 실행

```bash
# 인프라 (MySQL, Redis, Kafka, Elasticsearch)
docker compose -f docker/docker-compose-infra.yaml up -d

# 모니터링 (Prometheus, Grafana, Zipkin)
docker compose -f docker/docker-compose-monitoring.yaml up -d

# 로깅 (OpenSearch, Fluent Bit)
docker compose -f docker/docker-compose-logging.yaml up -d
```

### 애플리케이션 빌드 및 실행

```bash
# 빌드
./gradlew build

# API 서버 실행
./gradlew :applications:api:bootRun

# WebSocket 서버 실행
./gradlew :applications:websocket:bootRun

# SSE 서버 실행
./gradlew :applications:sse:bootRun

# Worker 실행
./gradlew :applications:worker:bootRun

# Batch 실행
./gradlew :applications:batch:bootRun
```

Windows에서는 `./gradlew` 대신 `gradlew.bat`을 사용합니다.

### 테스트

```bash
# 전체 테스트
./gradlew test

# 커버리지 리포트
./gradlew jacocoTestReport

# 부하 테스트 (k6)
k6 run k6/test.js
```

### 확인

| 서비스                   | URL                                           | 용도       |
|-----------------------|-----------------------------------------------|----------|
| Swagger UI            | http://localhost:8080/swagger-ui/index.html   | API 문서   |
| Grafana               | http://localhost:3000                         | 메트릭 대시보드 |
| Prometheus            | http://localhost:9090                         | 메트릭 수집   |
| Zipkin                | http://localhost:9411                         | 분산 트레이싱  |
| OpenSearch Dashboards | http://localhost:5601                         | 로그 분석    |

---

# 🤝 협업 방식

- 이슈 · PR 템플릿을 만들어 공통으로 사용
- 브랜치를 만들면 GitHub Actions가 Jira 이슈 담당자를 자동 지정
- PR이 열리면 GitHub Actions가 리뷰어를 지정하고 Slack DM으로 리뷰 요청
- PR은 팀원 1명 이상의 승인 후 Merge
- 코드 스타일: Checkstyle(Google Java Style Guide) · Spotless(Eclipse 포매터), 테스트 커버리지: JaCoCo · Codecov
