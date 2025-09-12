package org.fiap.framesextractor.infrastructure.adapter.message.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.fiap.framesextractor.application.port.driver.ExtractFramesUseCase;
import org.fiap.framesextractor.domain.model.Job;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueUrlRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
@RequiredArgsConstructor
public class SqsJobEventsAdapter {

    private final SqsClient sqs;
    private final SqsConsumerProperties props;
    private final ExtractFramesUseCase extractFramesUseCase;

    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    private volatile String queueUrl; // Mantém a URL em cache após a primeira resolução
    private ExecutorService executor;

    @PostConstruct
    void init() {
        if (!props.isEnabled()) {
            log.warn("SQS consumer DISABLED via config.");
            return;
        }
        this.executor = new ThreadPoolExecutor(
                props.getConcurrency(),
                props.getConcurrency(),
                30, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(props.getConcurrency() * 10),
                (r, executor) -> log.warn("Task rejected. Pool is full.")
        );
        log.info("SQS consumer inicializado. Concorrência={}, Intervalo de poll={}ms",
                props.getConcurrency(), props.getPollIntervalMillis());
    }

    @PreDestroy
    void shutdown() {
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    @Scheduled(fixedDelayString = "${app.messaging.sqs.consumer.poll-interval-millis:1000}")
    public void poll() {
        if (!props.isEnabled()) return;

        // Resolução "lazy" da URL. Acontece na primeira execução do poll.
        if (this.queueUrl == null) {
            this.queueUrl = resolveQueueUrl();
            log.info("URL da fila SQS resolvida para: {}", this.queueUrl);
        }

        try {
            ReceiveMessageRequest request = ReceiveMessageRequest.builder()
                    .queueUrl(queueUrl)
                    .maxNumberOfMessages(props.getMaxMessages())
                    .waitTimeSeconds(props.getWaitTimeSeconds())
                    .visibilityTimeout(props.getVisibilityTimeoutSeconds() > 0 ? props.getVisibilityTimeoutSeconds() : null)
                    .build();

            List<Message> messages = sqs.receiveMessage(request).messages();
            if (messages.isEmpty()) return;

            for (Message m : messages) {
                executor.submit(() -> processMessage(m));
            }
        } catch (Exception e) {
            log.error("Falha no poll do SQS: {}", e.getMessage(), e);
        }
    }

    private void processMessage(Message message) {
        try {
            log.info("Processando mensagem: {}", message.messageId());
            Job job = objectMapper.readValue(message.body(), Job.class);

            extractFramesUseCase.extractFrames(job);

            sqs.deleteMessage(DeleteMessageRequest.builder()
                    .queueUrl(queueUrl)
                    .receiptHandle(message.receiptHandle())
                    .build());
            log.info("Mensagem {} processada e removida com sucesso.", message.messageId());

        } catch (Exception e) {
            log.error("Erro ao processar mensagem {}: {}. A mensagem retornará à fila.", message.messageId(), e.getMessage(), e);
        }
    }

    private String resolveQueueUrl() {
        if (props.getQueueUrl() != null && !props.getQueueUrl().isBlank()) {
            return props.getQueueUrl();
        }
        if (props.getQueueName() == null || props.getQueueName().isBlank()) {
            throw new IllegalStateException("Configure app.messaging.sqs.consumer.queueUrl OU queueName");
        }
        return sqs.getQueueUrl(GetQueueUrlRequest.builder().queueName(props.getQueueName()).build()).queueUrl();
    }
}

