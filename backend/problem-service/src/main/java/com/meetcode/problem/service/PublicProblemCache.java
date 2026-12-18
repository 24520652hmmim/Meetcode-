package com.meetcode.problem.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.problem.config.ProblemSettings;
import com.meetcode.problem.domain.ProblemModels.Language;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
public class PublicProblemCache {
    private static final String PREFIX="meetcode:problem:public:v1:";
    private static final String INDEX=PREFIX+"entries";
    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final ProblemSettings settings;
    private final MeterRegistry metrics;
    public PublicProblemCache(StringRedisTemplate redis,ObjectMapper mapper,ProblemSettings settings,MeterRegistry metrics) {
        this.redis=redis; this.mapper=mapper; this.settings=settings; this.metrics=metrics;
    }
    public String key(String id,long version,String kind) { return PREFIX+id+":"+version+":"+kind; }
    public <T> Optional<T> get(String key,Class<T> type) {
        try {
            String json=redis.opsForValue().get(key);
            if(json==null) { metrics.counter("meetcode.problem.cache.misses").increment(); return Optional.empty(); }
            if(json.getBytes(StandardCharsets.UTF_8).length>settings.cacheMaxValueBytes()) return Optional.empty();
            T result=mapper.readValue(json,type); metrics.counter("meetcode.problem.cache.hits").increment();
            return Optional.of(result);
        } catch(Exception unavailable) { failure(); return Optional.empty(); }
    }
    public void put(String key,Object publicDto) {
        try {
            String json=mapper.writeValueAsString(publicDto);
            if(json.getBytes(StandardCharsets.UTF_8).length>settings.cacheMaxValueBytes()) return;
            redis.opsForValue().set(key,json,Duration.ofSeconds(settings.cacheTtlSeconds()));
            long now=System.currentTimeMillis();
            redis.opsForZSet().removeRangeByScore(INDEX,Double.NEGATIVE_INFINITY,now-settings.cacheTtlSeconds()*1000L);
            redis.opsForZSet().add(INDEX,key,now);
            redis.expire(INDEX,Duration.ofSeconds(settings.cacheTtlSeconds()+60));
            Long count=redis.opsForZSet().zCard(INDEX);
            if(count!=null && count>settings.cacheMaxEntries()) {
                Set<String> victims=redis.opsForZSet().range(INDEX,0,count-settings.cacheMaxEntries()-1);
                if(victims!=null) for(String victim:victims) {
                    if(victim.matches("meetcode:problem:public:v1:[0-9a-f-]{36}:[1-9][0-9]*:(detail|examples|template:(JAVA|CPP|PYTHON))")) redis.delete(victim);
                    redis.opsForZSet().remove(INDEX,victim);
                }
            }
        } catch(Exception unavailable) { failure(); }
    }
    public void evict(String id,Long version) {
        if(version==null) return;
        try {
            List<String> keys=new ArrayList<>(List.of(key(id,version,"detail"),key(id,version,"examples")));
            for(Language language:Language.values()) keys.add(key(id,version,"template:"+language));
            redis.delete(keys); redis.opsForZSet().remove(INDEX,keys.toArray());
        } catch(Exception unavailable) { failure(); }
    }
    private void failure() { metrics.counter("meetcode.problem.cache.failures").increment(); }
}
