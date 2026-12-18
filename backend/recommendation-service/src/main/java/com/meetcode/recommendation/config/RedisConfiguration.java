package com.meetcode.recommendation.config;
import org.springframework.context.annotation.*;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
@Configuration public class RedisConfiguration {
 @Bean StringRedisTemplate redisTemplate(RedisConnectionFactory factory){return new StringRedisTemplate(factory);}
 public static final String KEY_PREFIX="meetcode:recommendation:";
}
