package com.mopl.cache.config;

import com.mopl.cache.CacheMetrics;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Import;

@AutoConfiguration
@Import({CacheConfig.class, CacheMetrics.class})
public class CacheAutoConfig {
}
