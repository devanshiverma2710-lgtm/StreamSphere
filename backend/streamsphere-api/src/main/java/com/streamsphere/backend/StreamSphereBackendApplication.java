package com.streamsphere.backend;

import com.streamsphere.backend.video.infrastructure.MultipartUploadProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(MultipartUploadProperties.class)
public class StreamSphereBackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(StreamSphereBackendApplication.class, args);
	}

}
