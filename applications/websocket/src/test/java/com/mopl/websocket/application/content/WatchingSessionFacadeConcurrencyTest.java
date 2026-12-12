package com.mopl.websocket.application.content;

import com.mopl.domain.fixture.ContentModelFixture;
import com.mopl.domain.fixture.UserModelFixture;
import com.mopl.domain.repository.watchingsession.WatchingSessionRepository;
import com.mopl.domain.service.content.ContentService;
import com.mopl.domain.service.user.UserService;
import com.mopl.test.support.IntegrationTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.redis.core.RedisTemplate;

import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

/**
 * 같은 사용자가 탭을 여러 개 동시에 열고 닫을 때 연결 수가 틀어지지 않는지 진짜 Redis로 확인한다.
 */
@IntegrationTestSupport
@DisplayName("WatchingSessionFacade 동시성 테스트")
class WatchingSessionFacadeConcurrencyTest {

    private static final int TAB_COUNT = 20;

    @Autowired
    private WatchingSessionFacade facade;

    @Autowired
    private WatchingSessionRepository repository;

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    // 사용자·콘텐츠 조회는 이 테스트의 관심사가 아니라 가짜로 대신한다
    @MockBean
    private UserService userService;

    @MockBean
    private ContentService contentService;

    private final UUID userId = UUID.randomUUID();
    private final UUID contentId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        given(userService.getById(userId)).willReturn(
            UserModelFixture.builder().set("id", userId).sample()
        );
        given(contentService.getById(contentId)).willReturn(
            ContentModelFixture.builder().set("id", contentId).sample()
        );
    }

    @AfterEach
    void tearDown() {
        redisTemplate.getConnectionFactory().getConnection().serverCommands().flushAll();
    }

    @Test
    @DisplayName("탭 20개를 동시에 열면, 19개를 닫아도 시청 중이고 20개를 다 닫아야 퇴장한다")
    void concurrentJoin_keepsEveryConnection() throws InterruptedException {
        // when: 탭 20개를 동시에 연다
        runAtSameTime(() -> facade.joinSession(contentId, userId));

        // then: 19개를 닫아도 아직 시청 중이어야 한다
        for (int i = 1; i < TAB_COUNT; i++) {
            assertThat(facade.leaveSession(contentId, userId))
                .as("%d번째 탭을 닫았을 때는 아직 퇴장하면 안 된다", i)
                .isNull();
            assertThat(repository.findByWatcherId(userId)).isPresent();
        }

        // 마지막 탭을 닫으면 퇴장한다
        assertThat(facade.leaveSession(contentId, userId)).isNotNull();
        assertThat(repository.findByWatcherId(userId)).isEmpty();
        assertThat(repository.countByContentId(contentId)).isZero();
    }

    @Test
    @DisplayName("탭 20개를 연 뒤 동시에 닫으면, 퇴장 알림은 1번이고 시청자 수는 0이 된다")
    void concurrentLeave_removesSessionExactlyOnce() throws InterruptedException {
        // given: 탭 20개를 하나씩 연다
        for (int i = 0; i < TAB_COUNT; i++) {
            facade.joinSession(contentId, userId);
        }

        // when: 탭 20개를 동시에 닫는다
        AtomicInteger leaveCount = new AtomicInteger();
        runAtSameTime(() -> {
            if (facade.leaveSession(contentId, userId) != null) {
                leaveCount.incrementAndGet();
            }
        });

        // then
        assertThat(leaveCount.get()).isEqualTo(1);
        assertThat(repository.findByWatcherId(userId)).isEmpty();
        assertThat(repository.countByContentId(contentId)).isZero();
    }

    /**
     * 스레드 20개를 준비시킨 뒤 동시에 출발시킨다. 작업 중 예외가 나면 테스트를 실패시킨다.
     */
    private void runAtSameTime(Runnable task) throws InterruptedException {
        ExecutorService executor = Executors.newFixedThreadPool(TAB_COUNT);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(TAB_COUNT);
        Queue<Throwable> errors = new ConcurrentLinkedQueue<>();

        for (int i = 0; i < TAB_COUNT; i++) {
            executor.submit(() -> {
                try {
                    start.await();
                    task.run();
                } catch (Throwable e) {
                    errors.add(e);
                } finally {
                    done.countDown();
                }
            });
        }

        start.countDown();
        done.await();
        executor.shutdown();

        assertThat(errors).isEmpty();
    }
}
