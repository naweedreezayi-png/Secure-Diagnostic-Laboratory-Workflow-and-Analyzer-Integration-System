package com.kabul.labworkflow.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.jsontype.BasicPolymorphicTypeValidator;
import com.fasterxml.jackson.databind.jsontype.PolymorphicTypeValidator;
import com.fasterxml.jackson.databind.ObjectMapper.DefaultTyping;
import org.springframework.boot.autoconfigure.cache.RedisCacheManagerBuilderCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;

import java.time.Duration;

/**
 * Configures Redis-backed caching (used under the "docker" profile - see
 * application-docker.yml, {@code spring.cache.type: redis}) to serialize
 * cached values as JSON rather than Spring Boot's default Java
 * serialization.
 * <p>
 * This matters concretely for this project: {@link com.kabul.labworkflow.service.AnalyticsService}
 * caches a Java {@code record} return value, and records do not implement
 * {@code Serializable} by default - JDK serialization would throw
 * {@code NotSerializableException} the first time that cache entry was
 * written. JSON serialization (via Jackson, which already understands
 * records natively) avoids that class of bug for this and any future
 * cached type, with the added benefit that cached entries are readable in
 * {@code redis-cli} while debugging.
 * <p>
 * This bean only has an effect when a {@code RedisCacheManager} is
 * actually being built (i.e. under the "docker" profile); the default
 * profile uses Spring's simple in-memory cache and never touches this
 * class at all.
 */
@Configuration
@ConditionalOnClass(RedisConnectionFactory.class)
public class RedisCacheConfig {

    @Bean
    public RedisCacheManagerBuilderCustomizer redisCacheManagerBuilderCustomizer() {
        ObjectMapper mapper = new ObjectMapper();
        // Polymorphic deserialization with an allow-all validator
        // (LaissezFaireSubTypeValidator) is the textbook Jackson "gadget chain"
        // remote-code-execution vector: anyone able to write to the cache could
        // make the app instantiate arbitrary classes. Restrict it to an explicit
        // allow-list: our own domain/service types plus basic JDK value types.
        PolymorphicTypeValidator validator = BasicPolymorphicTypeValidator.builder()
                .allowIfSubType("com.kabul.labworkflow.")
                .allowIfSubType("java.util.")
                .allowIfSubType("java.lang.")
                .allowIfSubType("java.time.")
                .build();
        mapper.activateDefaultTyping(validator, DefaultTyping.NON_FINAL);
        GenericJackson2JsonRedisSerializer jsonSerializer = new GenericJackson2JsonRedisSerializer(mapper);

        RedisCacheConfiguration config = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(Duration.ofSeconds(30)) // analytics are near-real-time; a short TTL keeps them fresh
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(jsonSerializer))
                .disableCachingNullValues();

        return builder -> builder.cacheDefaults(config);
    }
}
