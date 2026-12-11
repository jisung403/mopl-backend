-- 캐시 실험용 콘텐츠 10,000개 + 콘텐츠당 태그 2~3개.
-- 태그 8개('[EXP] 태그 N', 고정 UUID 01990000-...)도 함께 만든다.
-- 다시 실행해도 중복되지 않도록 먼저 기존 실험 데이터를 지운다.
-- 실행: mysql --login-path=<로컬> --default-character-set=utf8mb4 mopl < k6/experiments/seed/cache-seed.sql
SOURCE k6/experiments/seed/cache-cleanup.sql;

SET SESSION cte_max_recursion_depth = 10001;

DROP TEMPORARY TABLE IF EXISTS exp_ids;
CREATE TEMPORARY TABLE exp_ids (
    n  INT PRIMARY KEY,
    id BINARY(16) NOT NULL
);

INSERT INTO exp_ids (n, id)
WITH RECURSIVE seq (n) AS (
    SELECT 1
    UNION ALL
    SELECT n + 1 FROM seq WHERE n < 10000
)
-- n에서 고정 UUID를 만들어 다시 시드해도 data/content-ids.json이 유효하다
SELECT n, UUID_TO_BIN(CONCAT('01990001-0000-7000-8000-', LPAD(HEX(n), 12, '0'))) FROM seq;

INSERT INTO contents (id, created_at, deleted_at, updated_at, type, title, description, thumbnail_path,
                      review_count, average_rating, popularity_score)
SELECT id,
       NOW(6),
       NULL,
       NOW(6),
       'movie',
       CONCAT('[EXP] 콘텐츠 ', n),
       CONCAT('캐시 실험용 콘텐츠 ', n, '. ', REPEAT('실험 데이터 설명 문장입니다. ', 12)),
       'contents/exp.png',
       0,
       0,
       0
FROM exp_ids;

-- 태그 idx 0~7 → 실험 태그 8개
DROP TEMPORARY TABLE IF EXISTS exp_tags;
CREATE TEMPORARY TABLE exp_tags (
    idx    INT PRIMARY KEY,
    tag_id BINARY(16) NOT NULL
);
INSERT INTO exp_tags (idx, tag_id)
SELECT n - 1, UUID_TO_BIN(CONCAT('01990000-0000-7000-8000-00000000000', n))
FROM (SELECT 1 n UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4
      UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8) k;

INSERT INTO tags (id, created_at, deleted_at, name)
SELECT tag_id, NOW(6), NULL, CONCAT('[EXP] 태그 ', idx + 1)
FROM exp_tags;

-- 모든 콘텐츠: n%8, (n+3)%8 두 개 / n%3=0이면 (n+5)%8 하나 더 (세 값은 항상 서로 다름)
INSERT INTO content_tags (id, created_at, deleted_at, content_id, tag_id)
SELECT UUID_TO_BIN(UUID()), NOW(6), NULL, e.id, t.tag_id
FROM exp_ids e
    JOIN exp_tags t
        ON t.idx = e.n % 8
        OR t.idx = (e.n + 3) % 8
        OR (e.n % 3 = 0 AND t.idx = (e.n + 5) % 8);

DROP TEMPORARY TABLE exp_tags;
DROP TEMPORARY TABLE exp_ids;
