package com.skyflow.api.cache;

import io.lettuce.core.ClientOptions;
import org.springframework.boot.data.redis.autoconfigure.LettuceClientOptionsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class RedisConfig {

    /**
     * When Redis is down, fail at once instead of queueing commands until a timeout,
     * so a dead cache adds no delay: requests just go to Postgres.
     * (Lettuce, the Redis client, still reconnects by itself once Redis is back.)
     */
    @Bean
    LettuceClientOptionsBuilderCustomizer failFastWhenRedisIsDown() {
        return options -> options.disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS);
    }
}
