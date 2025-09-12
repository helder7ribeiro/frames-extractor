package org.fiap.framesextractor;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.localstack.LocalStackContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Classe base abstrata para testes de integração.
 * Inicia o contêiner Docker (LocalStack) uma vez para todos os testes
 * que herdarem dela, e configura dinamicamente as propriedades da aplicação.
 * Esta implementação usa o padrão "Singleton Container" para garantir que o contêiner
 * seja compartilhado entre diferentes classes de teste.
 */
@SpringBootTest
@ActiveProfiles("test")
public abstract class AbstractIntegrationTest {

    static final LocalStackContainer localStackContainer;

    static {
        localStackContainer = new LocalStackContainer(DockerImageName.parse("localstack/localstack:latest"))
                .withServices(LocalStackContainer.Service.SQS, LocalStackContainer.Service.S3);

        localStackContainer.start();
    }

    @DynamicPropertySource
    static void overrideProperties(DynamicPropertyRegistry registry) {
        String sqsEndpoint = localStackContainer.getEndpointOverride(LocalStackContainer.Service.SQS).toString();
        String s3Endpoint = localStackContainer.getEndpointOverride(LocalStackContainer.Service.S3).toString();
        String region = localStackContainer.getRegion();
        String accessKey = localStackContainer.getAccessKey();
        String secretKey = localStackContainer.getSecretKey();

        // Propriedades globais (usadas pelo S3Client)
        registry.add("aws.endpoint", () -> s3Endpoint);
        registry.add("aws.region", () -> region);

        // Propriedades do consumidor SQS
        registry.add("app.messaging.sqs.consumer.endpoint", () -> sqsEndpoint);
        registry.add("app.messaging.sqs.consumer.region", () -> region);
        registry.add("app.messaging.sqs.consumer.accessKey", () -> accessKey);
        registry.add("app.messaging.sqs.consumer.secretKey", () -> secretKey);

        // Propriedades do publicador SQS (para futuros testes)
        registry.add("app.messaging.sqs.publisher.endpoint", () -> sqsEndpoint);
        registry.add("app.messaging.sqs.publisher.region", () -> region);
        registry.add("app.messaging.sqs.publisher.accessKey", () -> accessKey);
        registry.add("app.messaging.sqs.publisher.secretKey", () -> secretKey);
    }
}
