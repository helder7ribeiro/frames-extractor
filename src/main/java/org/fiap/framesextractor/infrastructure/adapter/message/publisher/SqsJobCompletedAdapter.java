package org.fiap.framesextractor.infrastructure.adapter.message.publisher;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.awspring.cloud.sns.core.SnsNotification;
import io.awspring.cloud.sns.core.SnsTemplate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.fiap.framesextractor.application.port.driven.JobCompleted;
import org.fiap.framesextractor.domain.model.Job;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsSessionCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.PublishRequest;

import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class SqsJobCompletedAdapter implements JobCompleted {

    private final SnsTemplate snsTemplate;

    @Value("${spring.cloud.aws.credentials.access-key}")
    private String accessKey;

    @Value("${spring.cloud.aws.credentials.secret-key}")
    private String secretKey;

    @Value("${spring.cloud.aws.credentials.session-token}")
    private String sessionToken;

    @Value("${spring.cloud.aws.region.static}")
    private String region;

    @Value("${aws.sns.topic-arn}")
    private String topicArn;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public void jobCompleted(Job saved) {
        AwsSessionCredentials sessionCredentials = AwsSessionCredentials.create(
                accessKey,
                secretKey,
                sessionToken
        );

        try (SnsClient snsClient = SnsClient.builder()
                .region(Region.of(region))
                .credentialsProvider(StaticCredentialsProvider.create(sessionCredentials))
                .build()) {
            String body = serialize(saved);

            PublishRequest request = PublishRequest.builder()
                    .message(body)
                    .topicArn(topicArn)
                    .messageGroupId("default")
                    .messageDeduplicationId(UUID.randomUUID().toString())
                    .build();

            snsClient.publish(request);

            log.info("Adaptador SNS publicou a notificação com sucesso.");
        } catch (Exception e) {
            log.error("Erro ao publicar notificação no SNS: {}", e.getMessage());
            throw new RuntimeException("Falha ao enviar notificação via SNS.", e);
        }
    }

    private String serialize(Job payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Falha ao serializar payload SQS", e);
        }
    }

}
