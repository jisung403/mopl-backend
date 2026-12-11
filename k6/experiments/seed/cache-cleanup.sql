-- 캐시 실험 데이터 삭제: '[EXP]'로 시작하는 콘텐츠·태그와 그 연결만 지운다.
-- 실행: mysql --login-path=<로컬> --default-character-set=utf8mb4 mopl < k6/experiments/seed/cache-cleanup.sql
DELETE ct
FROM content_tags ct
    JOIN contents c ON c.id = ct.content_id
WHERE c.title LIKE '[EXP]%';

DELETE FROM contents
WHERE title LIKE '[EXP]%';

DELETE FROM tags
WHERE name LIKE '[EXP]%';
