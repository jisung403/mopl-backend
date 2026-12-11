-- 부하 테스트가 조회할 [EXP] 콘텐츠 ID 1,000개를 JSON 배열 한 줄로 출력한다. RAND(42)라 항상 같은 목록.
-- 실행: mysql --login-path=<로컬> -N -B mopl_exp < k6/experiments/seed/export-content-ids.sql > k6/experiments/data/content-ids.json
SELECT JSON_ARRAYAGG(id)
FROM (SELECT BIN_TO_UUID(id) AS id
      FROM contents
      WHERE title LIKE '[EXP]%'
      ORDER BY RAND(42)
      LIMIT 1000) picked;
