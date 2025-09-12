package org.fiap.framesextractor;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties
public class FramesExtractorApplication {

    public static void main(String[] args) {
        SpringApplication.run(FramesExtractorApplication.class, args);
    }

}
