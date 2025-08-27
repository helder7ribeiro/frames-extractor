package org.fiap.framesextractor.infrastructure.adapter.message.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.fiap.framesextractor.application.port.driver.JobVideoReceivedHandler;
import org.fiap.framesextractor.domain.model.Job;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.*;

import java.util.List;
import java.util.concurrent.*;

@Slf4j
@Component
@RequiredArgsConstructor
public class SqsJobEventsAdapter {

    private final SqsClient sqs;
    private final SqsConsumerProperties props;
    private final JobVideoReceivedHandler handler;

    private final ObjectMapper objectMapper;

    private volatile String queueUrl;
    private ExecutorService executor;

    @PostConstruct
    void init() {
        if (!props.isEnabled()) {
            log.warn("SQS consumer DISABLED via config.");
            return;
        }
        this.queueUrl = resolveQueueUrl();
        this.executor = new ThreadPoolExecutor(
                props.getConcurrency(),
                props.getConcurrency(),
                30, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(props.getConcurrency() * 10),
                new ThreadFactory() {
                    private final ThreadFactory tf = Executors.defaultThreadFactory();
                    @Override public Thread newThread(Runnable r) {
                        Thread t = tf.newThread(r);
                        t.setName("sqs-consumer-" + t.getId());
                        t.setDaemon(true);
                        return t;
                    }
                },
                new ThreadPoolExecutor.CallerRunsPolicy()
        );
        log.info("SQS consumer inicializado. queueUrl={}, concurrency={}, pollInterval={}ms",
                queueUrl, props.getConcurrency(), props.getPollIntervalMillis());
    }

    @PreDestroy
    void shutdown() {
        if (executor != null) executor.shutdownNow();
    }

    @Scheduled(fixedDelayString = "${app.messaging.sqs.consumer.poll-interval-millis:1000}")
    public void poll() {
        if (!props.isEnabled()) return;

        try {
            ReceiveMessageRequest.Builder rb = ReceiveMessageRequest.builder()
                    .queueUrl(queueUrl)
                    .maxNumberOfMessages(props.getMaxMessages())
                    .waitTimeSeconds(props.getWaitTimeSeconds())
                    .messageAttributeNames("All")
                    .attributeNames(QueueAttributeName.ALL);

            if (props.getVisibilityTimeoutSeconds() > 0) {
                rb = rb.visibilityTimeout(props.getVisibilityTimeoutSeconds());
            }

            ReceiveMessageResponse resp = sqs.receiveMessage(rb.build());
            List<Message> messages = resp.messages();
            if (messages == null || messages.isEmpty()) return;

            for (Message m : messages) {
                executor.submit(() -> processMessage(m));
            }
        } catch (Exception e) {
            log.error("Falha no poll do SQS: {}", e.getMessage(), e);
        }
    }

    private void processMessage(Message m) {
        String receipt = m.receiptHandle();
        String body = m.body();

        ScheduledExecutorService visExt = null;
        ScheduledFuture<?> visTask = null;
        try {

            Job job = objectMapper.readValue(body, Job.class);

            if (props.getExtendVisibilitySeconds() > 0) {
                visExt = Executors.newSingleThreadScheduledExecutor(r -> {
                    Thread t = new Thread(r, "sqs-visibility-extender");
                    t.setDaemon(true);
                    return t;
                });
                int extendBy = props.getExtendVisibilitySeconds();
                visTask = visExt.scheduleAtFixedRate(
                        () -> safeExtendVisibility(receipt, extendBy),
                        extendBy / 2L,
                        extendBy / 2L,
                        TimeUnit.SECONDS
                );
            }

            handler.handle(job);

            deleteMessage(receipt);
            log.info("Mensagem processada e removida. messageId={}, jobId={}",
                    m.messageId(), job.getId());

        } catch (Throwable ex) {
            log.error("Erro ao processar mensagem: {} | body={}", ex.getMessage(), body, ex);
        } finally {
            if (visTask != null) visTask.cancel(true);
            if (visExt != null) visExt.shutdownNow();
        }
    }

    private void deleteMessage(String receipt) {
        try {
            sqs.deleteMessage(DeleteMessageRequest.builder()
                    .queueUrl(queueUrl)
                    .receiptHandle(receipt)
                    .build());
        } catch (Exception e) {
            log.warn("Falha ao deletar mensagem: {}", e.getMessage(), e);
        }
    }

    private void safeExtendVisibility(String receipt, int seconds) {
        try {
            sqs.changeMessageVisibility(ChangeMessageVisibilityRequest.builder()
                    .queueUrl(queueUrl)
                    .receiptHandle(receipt)
                    .visibilityTimeout(seconds)
                    .build());
        } catch (Exception e) {
            log.debug("Falha ao mudar visibility: {}", e.getMessage());
        }
    }

    private String resolveQueueUrl() {
        if (props.getQueueUrl() != null && !props.getQueueUrl().isBlank()) {
            return props.getQueueUrl();
        }
        if (props.getQueueName() == null || props.getQueueName().isBlank()) {
            throw new IllegalStateException("Configure app.messaging.sqs.consumer.queueUrl OU queueName");
        }
        GetQueueUrlResponse r = sqs.getQueueUrl(GetQueueUrlRequest.builder()
                .queueName(props.getQueueName()).build());
        return r.queueUrl();
    }
}
