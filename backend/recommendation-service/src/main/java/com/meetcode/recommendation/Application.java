package com.meetcode.recommendation;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
@org.springframework.context.annotation.Import(com.meetcode.security.mvc.ResourceServerConfiguration.class)
@org.springframework.boot.context.properties.EnableConfigurationProperties(com.meetcode.recommendation.config.RecommendationSettings.class)
@org.springframework.scheduling.annotation.EnableScheduling
@org.springframework.amqp.rabbit.annotation.EnableRabbit
@SpringBootApplication
public class Application { public static void main(String[] args){SpringApplication.run(Application.class,args);} }
