-- mysqld-exporter용 로컬 전용 계정 (docker/docker-compose-cache-exp.yaml의 기본값과 일치)
CREATE USER IF NOT EXISTS 'exporter'@'%' IDENTIFIED BY 'exporter' WITH MAX_USER_CONNECTIONS 3;
GRANT PROCESS, REPLICATION CLIENT, SELECT ON *.* TO 'exporter'@'%';
