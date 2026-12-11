package com.mopl.cache.config;

import com.mopl.cache.CacheMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("CacheAutoConfig 단위 테스트")
class CacheAutoConfigTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(CacheAutoConfig.class))
        .withBean(MeterRegistry.class, SimpleMeterRegistry::new)
        .withPropertyValues(
            "mopl.cache.key-prefix=mopl:",
            "mopl.cache.l1.maximum-size=10000",
            "mopl.cache.l1.ttl=30s",
            "mopl.cache.l1.record-stats=true",
            "mopl.cache.l2.default-ttl=10m",
            "mopl.cache.redis-enabled=false"
        );

    @Test
    @DisplayName("자동 설정만으로 CacheMetrics가 등록된다 (앱의 컴포넌트 스캔 범위와 무관)")
    void registersCacheMetrics() {
        contextRunner.run(context -> assertThat(context).hasSingleBean(CacheMetrics.class));
    }
}
