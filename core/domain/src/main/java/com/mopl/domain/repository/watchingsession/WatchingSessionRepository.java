package com.mopl.domain.repository.watchingsession;

import com.mopl.domain.model.watchingsession.WatchingSessionModel;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface WatchingSessionRepository {

    Optional<WatchingSessionModel> findByWatcherId(UUID watcherId);

    long countByContentId(UUID contentId);

    Map<UUID, Long> countByContentIdIn(List<UUID> contentIds);

    WatchingSessionModel save(WatchingSessionModel model);

    void delete(WatchingSessionModel model);

    /**
     * 처음 읽은 세션(expected)이 그 사이 바뀌지 않았을 때만 저장한다. (낙관적 동시성)
     * expected가 null이면 "세션이 없었다"는 뜻이다.
     *
     * @return 저장했으면 true, 다른 요청이 먼저 바꿔서 저장하지 않았으면 false
     */
    boolean saveIfUnchanged(WatchingSessionModel expected, WatchingSessionModel model);

    /**
     * 처음 읽은 세션(expected)이 그 사이 바뀌지 않았을 때만 삭제한다. (낙관적 동시성)
     *
     * @return 삭제했으면 true, 다른 요청이 먼저 바꿔서 삭제하지 않았으면 false
     */
    boolean deleteIfUnchanged(WatchingSessionModel expected);
}
