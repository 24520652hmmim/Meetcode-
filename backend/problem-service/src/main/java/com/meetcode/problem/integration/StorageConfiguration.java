package com.meetcode.problem.integration;
import io.minio.MinioClient;
import okhttp3.OkHttpClient;
import java.time.Duration;
import org.springframework.context.annotation.*;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.actuate.health.*;
@Configuration @EnableConfigurationProperties(StorageProperties.class)
public class StorageConfiguration {
 @Bean MinioClient minioClient(StorageProperties p){return MinioClient.builder().endpoint(p.endpoint()).credentials(p.accessKey(),p.secretKey()).region(p.region()).httpClient(new OkHttpClient.Builder().connectTimeout(Duration.ofSeconds(2)).readTimeout(Duration.ofSeconds(3)).writeTimeout(Duration.ofSeconds(3)).callTimeout(Duration.ofSeconds(4)).build()).build();}
 @Bean(name="minioHealthIndicator") HealthIndicator minioHealthIndicator(ObjectStorage storage){return ()->{try{return storage.available()?Health.up().build():Health.down().build();}catch(Exception ignored){return Health.down().build();}};}
}
