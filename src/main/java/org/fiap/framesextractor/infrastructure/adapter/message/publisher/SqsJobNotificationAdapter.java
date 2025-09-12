package org.fiap.framesextractor.infrastructure.adapter.message.publisher;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.fiap.framesextractor.application.port.driven.JobNotificationPort;
import org.fiap.framesextractor.domain.model.Job;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.*;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
public class SqsJobNotificationAdapter implements JobNotificationPort {

    private final SqsClient sqs;
    private final SqsMessagingProperties props;
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    private volatile String queueUrl;

    @PostConstruct
    void init() {
        this.queueUrl = resolveOrCreateQueue();
        log.info("Adaptador de notificação SQS pronto. queueUrl={}", queueUrl);
    }

    @Override
    public void notifyJobCompleted(Job job) {
        sendMessage(job, "JOB_COMPLETED");
    }

    @Override
    public void notifyJobFailed(Job job) {
        sendMessage(job, "JOB_FAILED");
    }

    private void sendMessage(Job job, String eventType) {
        if (queueUrl == null) {
            log.error("QueueURL não está inicializada. Não é possível enviar a notificação para o job {}", job.getId());
            return;
        }

        try {
            String body = objectMapper.writeValueAsString(job);
            SendMessageRequest.Builder requestBuilder = SendMessageRequest.builder()
                    .queueUrl(queueUrl)
                    .messageBody(body)
                    .messageAttributes(Map.of(
                            "eventType", MessageAttributeValue.builder().dataType("String").stringValue(eventType).build()
                    ));

            if (isFifo()) {
                String groupId = computeGroupId(job);
                String dedupId = job.getId().toString();
                requestBuilder.messageGroupId(groupId).messageDeduplicationId(dedupId);
            }

            SendMessageResponse response = sqs.sendMessage(requestBuilder.build());
            log.info("Notificação '{}' enviada para o job {}. MessageId: {}", eventType, job.getId(), response.messageId());

        } catch (JsonProcessingException e) {
            log.error("Falha ao serializar job {} para notificação SQS", job.getId(), e);
        } catch (SqsException e) {
            log.error("Falha ao enviar notificação SQS para o job {}", job.getId(), e);
        }
    }


    private String computeGroupId(Job job) {
        if (!isFifo()) return null;
        String strategy = Optional.ofNullable(props.getMessageGroupStrategy()).orElse("static");
        return switch (strategy) {
            case "user" -> (job.getUser() != null && job.getUser().getId() != null)
                    ? "user-" + job.getUser().getId()
                    : props.getStaticMessageGroupId();
            case "static" -> props.getStaticMessageGroupId();
            default -> "default-group";
        };
    }


    private boolean isFifo() {
        return Optional.ofNullable(props.getFifo()).orElseGet(() -> props.getQueueName().endsWith(".fifo"));
    }

    private String resolveOrCreateQueue() {
        try {
            return sqs.getQueueUrl(r -> r.queueName(props.getQueueName())).queueUrl();
        } catch (QueueDoesNotExistException e) {
            if (!props.isCreateQueueIfMissing()) {
                log.error("A fila SQS '{}' não existe e a criação automática está desabilitada.", props.getQueueName());
                throw new IllegalStateException("Fila SQS não encontrada: " + props.getQueueName());
            }

            log.info("Fila SQS '{}' não encontrada. Criando...", props.getQueueName());
            CreateQueueRequest.Builder createBuilder = CreateQueueRequest.builder().queueName(props.getQueueName());
            Map<QueueAttributeName, String> attributes = new HashMap<>();
            if (isFifo()) {
                attributes.put(QueueAttributeName.FIFO_QUEUE, "true");
                if (props.isContentBasedDeduplication()) {
                    attributes.put(QueueAttributeName.CONTENT_BASED_DEDUPLICATION, "true");
                }
            }
            createBuilder.attributes(attributes);
            return sqs.createQueue(createBuilder.build()).queueUrl();
        }
    }
}

