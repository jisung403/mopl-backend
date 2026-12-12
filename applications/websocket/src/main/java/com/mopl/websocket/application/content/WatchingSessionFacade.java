package com.mopl.websocket.application.content;

import com.mopl.domain.model.content.ContentModel;
import com.mopl.domain.model.user.UserModel;
import com.mopl.domain.model.watchingsession.WatchingSessionModel;
import com.mopl.domain.repository.watchingsession.WatchingSessionRepository;
import com.mopl.domain.service.content.ContentService;
import com.mopl.domain.service.user.UserService;
import com.mopl.dto.watchingsession.WatchingSessionResponseMapper;
import com.mopl.websocket.interfaces.event.content.dto.WatchingSessionChangeResponse;
import com.mopl.websocket.interfaces.event.content.dto.WatchingSessionChangeType;
import com.mopl.websocket.messaging.WebSocketBroadcaster;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class WatchingSessionFacade {

    private static final String WATCH_DESTINATION_PREFIX = "/sub/contents/";
    private static final String WATCH_DESTINATION_SUFFIX = "/watch";
    // 거절될 때마다 다른 탭 하나는 성공한 것이라, 한 사용자의 탭 수만큼만 다시 하면 끝난다. 넉넉히 잡은 상한
    private static final int MAX_ATTEMPTS = 100;

    private final WatchingSessionRepository watchingSessionRepository;
    private final UserService userService;
    private final ContentService contentService;
    private final WatchingSessionResponseMapper watchingSessionResponseMapper;
    private final WebSocketBroadcaster webSocketBroadcaster;

    public WatchingSessionChangeResponse joinSession(UUID contentId, UUID userId) {
        // 다른 탭이 그 사이 세션을 먼저 바꿨으면 저장이 거절된다. 그러면 다시 읽어서 처음부터 다시 한다
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            Optional<WatchingSessionModel> existingOpt = watchingSessionRepository.findByWatcherId(userId);

            WatchingSessionModel session;
            WatchingSessionModel expected = null;
            if (existingOpt.isPresent()) {
                WatchingSessionModel existing = existingOpt.get();
                if (existing.getContentId().equals(contentId)) {
                    session = existing.incrementConnectionCount();
                    expected = existing;
                } else {
                    broadcastLeave(existing);
                    watchingSessionRepository.delete(existing);
                    session = createNewSession(contentId, userId);
                }
            } else {
                session = createNewSession(contentId, userId);
            }

            if (watchingSessionRepository.saveIfUnchanged(expected, session)) {
                return new WatchingSessionChangeResponse(
                    WatchingSessionChangeType.JOIN,
                    watchingSessionResponseMapper.toResponse(session),
                    watchingSessionRepository.countByContentId(contentId)
                );
            }
        }
        throw new IllegalStateException("시청 세션 입장 재시도 횟수를 넘었습니다. userId=" + userId);
    }

    private void broadcastLeave(WatchingSessionModel session) {
        WatchingSessionChangeResponse leaveResponse = new WatchingSessionChangeResponse(
            WatchingSessionChangeType.LEAVE,
            watchingSessionResponseMapper.toResponse(session),
            watchingSessionRepository.countByContentId(session.getContentId()) - 1
        );
        webSocketBroadcaster.broadcast(buildWatchDestination(session.getContentId()), leaveResponse);
    }

    private String buildWatchDestination(UUID contentId) {
        return WATCH_DESTINATION_PREFIX + contentId + WATCH_DESTINATION_SUFFIX;
    }

    public WatchingSessionChangeResponse leaveSession(UUID contentId, UUID userId) {
        // 다른 탭이 그 사이 세션을 먼저 바꿨으면 저장·삭제가 거절된다. 그러면 다시 읽어서 처음부터 다시 한다
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            Optional<WatchingSessionModel> existingOpt = watchingSessionRepository.findByWatcherId(userId);

            if (existingOpt.isEmpty() || !existingOpt.get().getContentId().equals(contentId)) {
                return null;
            }

            WatchingSessionModel existing = existingOpt.get();
            WatchingSessionModel session = existing.decrementConnectionCount();

            if (session.hasNoConnections()) {
                if (watchingSessionRepository.deleteIfUnchanged(existing)) {
                    return new WatchingSessionChangeResponse(
                        WatchingSessionChangeType.LEAVE,
                        watchingSessionResponseMapper.toResponse(existing),
                        watchingSessionRepository.countByContentId(contentId)
                    );
                }
            } else if (watchingSessionRepository.saveIfUnchanged(existing, session)) {
                return null;
            }
        }
        throw new IllegalStateException("시청 세션 퇴장 재시도 횟수를 넘었습니다. userId=" + userId);
    }

    private WatchingSessionModel createNewSession(UUID contentId, UUID userId) {
        ContentModel content = contentService.getById(contentId);
        UserModel watcher = userService.getById(userId);
        return WatchingSessionModel.create(
            watcher.getId(),
            watcher.getName(),
            watcher.getProfileImagePath(),
            content.getId(),
            content.getTitle()
        );
    }
}
