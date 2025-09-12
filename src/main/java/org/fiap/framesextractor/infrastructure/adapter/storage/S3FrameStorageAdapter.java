package org.fiap.framesextractor.infrastructure.adapter.storage;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.fiap.framesextractor.application.port.driven.FrameStoragePort;
import org.fiap.framesextractor.domain.exception.StorageException;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.core.sync.ResponseTransformer;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Component
@RequiredArgsConstructor
public class S3FrameStorageAdapter implements FrameStoragePort {

    private final S3Client s3;
    private final S3Props props;

    private static final int MIN_PART_SIZE = 8 * 1024 * 1024;
    private static final Pattern S3_URI_PATTERN = Pattern.compile("^s3://([^/]+)/(.+)$");

    @Override
    public Path downloadVideoToTempFile(String sourceUri, String correlationId) {
        S3Ref ref = parseS3Uri(sourceUri);
        String safeFilename = getSafeFilename(ref.key());
        Path tempFile = null;

        try {
            tempFile = Files.createTempFile("frames-extractor-" + correlationId + "-", "-" + safeFilename);
            log.info("Baixando s3://{}/{} para arquivo temporário: {}", ref.bucket(), ref.key(), tempFile);

            // Abre um OutputStream para o arquivo temporário, truncando-o se ele já existir.
            try (OutputStream out = Files.newOutputStream(tempFile, StandardOpenOption.TRUNCATE_EXISTING)) {
                s3.getObject(
                        GetObjectRequest.builder().bucket(ref.bucket()).key(ref.key()).build(),
                        ResponseTransformer.toOutputStream(out)
                );
            }

            log.info("Download concluído. Tamanho: {} bytes", Files.size(tempFile));
            return tempFile;
        } catch (IOException | S3Exception e) {
            // Se houver um erro, tenta apagar o arquivo temporário para não deixar lixo.
            if (tempFile != null) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException cleanupException) {
                    log.warn("Falha ao limpar arquivo temporário após erro: {}", tempFile, cleanupException);
                }
            }
            throw new StorageException("Falha ao baixar vídeo do S3: " + sourceUri, e);
        }
    }

    @Override
    public String uploadFramesZip(InputStream inputStream, String destinationKey, String correlationId) {
        String bucket = props.bucket();
        log.info("Iniciando upload multipart para s3://{}/{} (corr={})", bucket, destinationKey, correlationId);

        CreateMultipartUploadResponse createResponse = s3.createMultipartUpload(
                CreateMultipartUploadRequest.builder()
                        .bucket(bucket)
                        .key(destinationKey)
                        .contentType("application/zip")
                        .build()
        );
        String uploadId = createResponse.uploadId();
        List<CompletedPart> completedParts = new ArrayList<>();
        int partNumber = 1;
        long totalBytes = 0;

        try {
            byte[] buffer = new byte[MIN_PART_SIZE];
            int bytesRead;
            while ((bytesRead = fillBuffer(inputStream, buffer)) > 0) {
                byte[] dataToUpload = Arrays.copyOf(buffer, bytesRead);

                UploadPartResponse partResponse = s3.uploadPart(
                        UploadPartRequest.builder()
                                .bucket(bucket)
                                .key(destinationKey)
                                .uploadId(uploadId)
                                .partNumber(partNumber)
                                .contentLength((long) bytesRead)
                                .build(),
                        RequestBody.fromBytes(dataToUpload)
                );
                completedParts.add(CompletedPart.builder().partNumber(partNumber).eTag(partResponse.eTag()).build());
                totalBytes += bytesRead;
                log.info("Upload progresso (corr={}): parte {} enviada ({} bytes), total={}",
                        correlationId, partNumber, bytesRead, totalBytes);
                partNumber++;
            }

            CompleteMultipartUploadResponse completeResponse = s3.completeMultipartUpload(
                    CompleteMultipartUploadRequest.builder()
                            .bucket(bucket)
                            .key(destinationKey)
                            .uploadId(uploadId)
                            .multipartUpload(CompletedMultipartUpload.builder().parts(completedParts).build())
                            .build()
            );

            String finalUri = "s3://" + bucket + "/" + destinationKey;
            log.info("Upload completo (corr={}). Objeto disponível em: {}", correlationId, finalUri);
            return finalUri;

        } catch (Exception e) {
            log.error("Falha durante o upload multipart (corr={}). Abortando...", correlationId, e);
            s3.abortMultipartUpload(AbortMultipartUploadRequest.builder()
                    .bucket(bucket).key(destinationKey).uploadId(uploadId).build());
            throw new StorageException("Falha no upload do arquivo ZIP para o S3", e);
        }
    }

    private int fillBuffer(InputStream in, byte[] buffer) throws IOException {
        int bytesRead = 0;
        int read;
        while (bytesRead < buffer.length && (read = in.read(buffer, bytesRead, buffer.length - bytesRead)) != -1) {
            bytesRead += read;
        }
        return bytesRead;
    }

    private S3Ref parseS3Uri(String uri) {
        Matcher matcher = S3_URI_PATTERN.matcher(uri);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("URI S3 inválida: " + uri);
        }
        return new S3Ref(matcher.group(1), matcher.group(2));
    }

    private String getSafeFilename(String key) {
        int lastSlash = key.lastIndexOf('/');
        String filename = (lastSlash >= 0) ? key.substring(lastSlash + 1) : key;
        return filename.replaceAll("[^a-zA-Z0-9.\\-]", "_");
    }

    private record S3Ref(String bucket, String key) {
    }
}

