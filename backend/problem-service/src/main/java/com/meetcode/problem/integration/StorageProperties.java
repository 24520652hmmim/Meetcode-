package com.meetcode.problem.integration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;
import jakarta.validation.constraints.*;
@Validated @ConfigurationProperties("meetcode.storage")
public record StorageProperties(@NotBlank String endpoint,@NotBlank String accessKey,@NotBlank String secretKey,@NotBlank String bucket,@NotBlank String region) {
 @Override public String toString(){return "StorageProperties[redacted]";}
}
