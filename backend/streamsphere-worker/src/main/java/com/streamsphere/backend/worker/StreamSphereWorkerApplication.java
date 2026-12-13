package com.streamsphere.backend.worker;

import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication(scanBasePackages = "com.streamsphere.backend")
@EntityScan(basePackages = "com.streamsphere.backend")
@EnableJpaRepositories(basePackages = "com.streamsphere.backend")
public class StreamSphereWorkerApplication {

    public static void main(String[] args) {
        new SpringApplicationBuilder(StreamSphereWorkerApplication.class)
                .web(WebApplicationType.NONE)
                .run(args);
    }
}
