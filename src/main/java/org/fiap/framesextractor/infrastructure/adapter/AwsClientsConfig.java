package org.fiap.framesextractor.infrastructure.adapter;

import lombok.RequiredArgsConstructor;
import org.fiap.framesextractor.infrastructure.adapter.message.consumer.SqsConsumerProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsSessionCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;

@Configuration
@RequiredArgsConstructor
public class AwsClientsConfig {

    @Value("${aws.region:us-east-1}")
    private String region;

    private final SqsConsumerProperties props;

    private StaticCredentialsProvider creds() {
        return StaticCredentialsProvider.create(
                AwsSessionCredentials.create(props.getAccessKey(), props.getSecretKey(), props.getSessionToken()));
    }

    @Bean
    public S3Client s3Client() {
        return S3Client.builder()
                .region(Region.of(region))
                .credentialsProvider(creds())
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(true)
                        .build())
                .build();
    }


}
