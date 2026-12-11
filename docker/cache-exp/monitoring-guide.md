# 캐시 실험 모니터링

`docker/docker-compose-cache-exp.yaml`이 쓰는 설정이다. 기존 모니터링 스택(`docker-compose-monitoring.yaml`)과 볼륨을 공유하지 않는다.

- Grafana: http://localhost:3000 (admin/admin) → MOPL / cache-experiment
- 대시보드 원본: `grafana/dashboards/cache-experiment.json` (Grafana에서 패널을 고치면 Share → Export로 JSON을 다시 저장)
