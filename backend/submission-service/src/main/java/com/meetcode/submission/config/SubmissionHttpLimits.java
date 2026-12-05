package com.meetcode.submission.config;
import org.springframework.context.annotation.*;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
@Configuration(proxyBeanMethods=false)
public class SubmissionHttpLimits {
    @Bean WebServerFactoryCustomizer<TomcatServletWebServerFactory> boundedUploadTimeout() {
        return factory -> factory.addConnectorCustomizers(connector -> {
            connector.setProperty("disableUploadTimeout","false");
            connector.setProperty("connectionUploadTimeout","10000");
        });
    }
}
