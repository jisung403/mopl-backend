package com.mopl.redis.repository.watchingsession;

import com.mopl.domain.model.watchingsession.WatchingSessionModel;
import com.mopl.domain.repository.watchingsession.WatchingSessionRepository;
import com.mopl.redis.config.RedisProperties;
import com.mopl.redis.support.WatchingSessionRedisKeys;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.stereotype.Repository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

@Repository
@RequiredArgsConstructor
public class RedisWatchingSessionRepositoryImpl implements WatchingSessionRepository {

    private final RedisTemplate<String, Object> redisTemplate;
    private final RedisProperties redisProperties;

    @Override
    public Optional<WatchingSessionModel> findByWatcherId(UUID watcherId) {
        Object stored = redisTemplate.opsForValue().get(
            WatchingSessionRedisKeys.watcherSessionKey(watcherId)
        );

        if (stored instanceof WatchingSessionModel model) {
            return Optional.of(model);
        }

        return Optional.empty();
    }

    @Override
    public long countByContentId(UUID contentId) {
        Long size = redisTemplate.opsForZSet().zCard(
            WatchingSessionRedisKeys.contentWatchersKey(contentId)
        );
        return size != null ? size : 0L;
    }

    @Override
    public Map<UUID, Long> countByContentIdIn(List<UUID> contentIds) {
        if (contentIds.isEmpty()) {
            return Map.of();
        }

        List<Object> results = redisTemplate.executePipelined((RedisCallback<Object>) connection -> {
            for (UUID contentId : contentIds) {
                byte[] key = WatchingSessionRedisKeys.contentWatchersKey(contentId).getBytes();
                connection.zSetCommands().zCard(key);
            }
            return null;
        });

        Map<UUID, Long> result = new HashMap<>();
        for (int i = 0; i < contentIds.size(); i++) {
            Long count = (Long) results.get(i);
            result.put(contentIds.get(i), count != null ? count : 0L);
        }
        return result;
    }

    @Override
    public WatchingSessionModel save(WatchingSessionModel model) {
        UUID watcherId = model.getWatcherId();
        UUID contentId = model.getContentId();

        String sessionKey = WatchingSessionRedisKeys.watcherSessionKey(watcherId);
        String watchersKey = WatchingSessionRedisKeys.contentWatchersKey(contentId);

        redisTemplate.opsForValue().set(
            sessionKey,
            model,
            redisProperties.watchingSession().ttl()
        );

        long score = model.getCreatedAt().toEpochMilli();
        redisTemplate.opsForZSet().add(watchersKey, watcherId.toString(), score);
        redisTemplate.expire(watchersKey, redisProperties.watchingSession().ttl());

        return model;
    }

    @Override
    public void delete(WatchingSessionModel model) {
        if (model == null || model.getWatcherId() == null) {
            return;
        }

        UUID watcherId = model.getWatcherId();
        String sessionKey = WatchingSessionRedisKeys.watcherSessionKey(watcherId);

        UUID contentId = model.getContentId();
        if (contentId == null) {
            Object stored = redisTemplate.opsForValue().get(sessionKey);
            if (stored instanceof WatchingSessionModel storedModel) {
                contentId = storedModel.getContentId();
            }
        }

        redisTemplate.delete(sessionKey);

        if (contentId != null) {
            redisTemplate.opsForZSet().remove(
                WatchingSessionRedisKeys.contentWatchersKey(contentId),
                watcherId.toString()
            );
        }
    }

    @Override
    public boolean saveIfUnchanged(WatchingSessionModel expected, WatchingSessionModel model) {
        UUID watcherId = model.getWatcherId();
        String sessionKey = WatchingSessionRedisKeys.watcherSessionKey(watcherId);
        String watchersKey = WatchingSessionRedisKeys.contentWatchersKey(model.getContentId());

        return writeIfUnchanged(sessionKey, expected, operations -> {
            operations.opsForValue().set(sessionKey, model, redisProperties.watchingSession().ttl());
            operations.opsForZSet().add(watchersKey, watcherId.toString(), model.getCreatedAt().toEpochMilli());
            operations.expire(watchersKey, redisProperties.watchingSession().ttl());
        });
    }

    @Override
    public boolean deleteIfUnchanged(WatchingSessionModel expected) {
        UUID watcherId = expected.getWatcherId();
        String sessionKey = WatchingSessionRedisKeys.watcherSessionKey(watcherId);
        String watchersKey = WatchingSessionRedisKeys.contentWatchersKey(expected.getContentId());

        return writeIfUnchanged(sessionKey, expected, operations -> {
            operations.delete(sessionKey);
            operations.opsForZSet().remove(watchersKey, watcherId.toString());
        });
    }

    /**
     * "처음 읽은 뒤로 세션이 안 바뀌었을 때만 쓰기"를 Redis 기본 기능으로 한다.
     * 1. WATCH: 세션 키를 지켜보기 시작한다
     * 2. 지금 값이 처음 읽은 값(expected)과 다르면 바로 포기한다
     * 3. MULTI ~ EXEC: 쓰기 명령을 모아 실행한다. WATCH 뒤에 누가 세션 키를 바꿨다면 Redis가 실행을 취소한다
     */
    private boolean writeIfUnchanged(
        String sessionKey,
        WatchingSessionModel expected,
        Consumer<RedisOperations<String, Object>> writes
    ) {
        List<Object> results = redisTemplate.execute(new SessionCallback<List<Object>>() {

            @Override
            @SuppressWarnings("unchecked")
            public <K, V> List<Object> execute(RedisOperations<K, V> redisOperations) {
                RedisOperations<String, Object> operations = (RedisOperations<String, Object>) redisOperations;
                operations.watch(sessionKey);
                if (!Objects.equals(operations.opsForValue().get(sessionKey), expected)) {
                    operations.unwatch();
                    return List.of();
                }
                operations.multi();
                writes.accept(operations);
                return operations.exec();
            }
        });
        // 취소되면 EXEC 결과가 빈 목록으로 온다
        return results != null && !results.isEmpty();
    }
}
