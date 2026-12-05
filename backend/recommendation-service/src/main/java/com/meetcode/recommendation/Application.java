package com.meetcode.recommendation;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
@org.springframework.context.annotation.Import(com.meetcode.security.mvc.ResourceServerConfiguration.class)
@SpringBootApplication
public class Application { public static void main(String[] args){SpringApplication.run(Application.class,args);} }
