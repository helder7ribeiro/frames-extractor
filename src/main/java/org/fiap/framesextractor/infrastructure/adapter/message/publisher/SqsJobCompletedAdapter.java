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

@Slf4j
@Component
@RequiredArgsConstructor
public class SqsJobCompletedAdapter implements JobCompleted {

    private final SnsTemplate snsTemplate;

    @Value("${aws.sns.topic-arn}")
    private String arnTopicoSns;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public void jobCompleted(Job saved) {
        try {
            String body = serialize(saved);
            SnsNotification<String> notification = SnsNotification.builder(body)
                    .groupId("default")
                    .deduplicationId("theDeduplicationId")
                    .build();
            snsTemplate.sendNotification(this.arnTopicoSns, notification);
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
