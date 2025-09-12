package org.fiap.framesextractor.infrastructure.adapter.storage;

import org.fiap.framesextractor.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.DeleteBucketRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class S3FrameStorageAdapterTest extends AbstractIntegrationTest {

    @Autowired
    private S3FrameStorageAdapter s3Adapter;

    @Autowired
    private S3Client s3Client;

    @Autowired
    private S3Props s3Props;

    private String bucketName;

    @BeforeEach
    void setUp() {
        bucketName = s3Props.bucket();
        // Cria o bucket antes de cada teste
        s3Client.createBucket(CreateBucketRequest.builder().bucket(bucketName).build());
    }

    @AfterEach
    void tearDown() {
        // Limpa e deleta o bucket após cada teste
        var listObjectsResponse = s3Client.listObjectsV2(ListObjectsV2Request.builder().bucket(bucketName).build());
        for (var s3Object : listObjectsResponse.contents()) {
            s3Client.deleteObject(DeleteObjectRequest.builder().bucket(bucketName).key(s3Object.key()).build());
        }
        s3Client.deleteBucket(DeleteBucketRequest.builder().bucket(bucketName).build());
    }

    @Test
    void deveFazerUploadEDownloadDeArquivoComSucesso() throws IOException {
        String correlationId = UUID.randomUUID().toString();
        String destinationKey = "zips/" + correlationId + ".zip";
        byte[] fileContent = "conteúdo do arquivo de teste".getBytes();
        InputStream inputStream = new ByteArrayInputStream(fileContent);

        String uploadedUri = s3Adapter.uploadFramesZip(inputStream, destinationKey, correlationId);
        Path downloadedFile = s3Adapter.downloadVideoToTempFile(uploadedUri, correlationId);

        assertNotNull(uploadedUri);
        assertEquals("s3://" + bucketName + "/" + destinationKey, uploadedUri);
        assertTrue(Files.exists(downloadedFile));

        byte[] downloadedContent = Files.readAllBytes(downloadedFile);
        assertArrayEquals(fileContent, downloadedContent);

        Files.delete(downloadedFile);
    }

    @Test
    void deveLancarExcecaoAoTentarBaixarDeBucketInexistente() {
        String uriInexistente = "s3://bucket-nao-existe/arquivo.zip";
        String correlationId = UUID.randomUUID().toString();

        var exception = assertThrows(Exception.class, () -> {
            s3Adapter.downloadVideoToTempFile(uriInexistente, correlationId);
        });

        assertTrue(exception.getMessage().contains("Falha ao baixar vídeo do S3"));
    }
}
