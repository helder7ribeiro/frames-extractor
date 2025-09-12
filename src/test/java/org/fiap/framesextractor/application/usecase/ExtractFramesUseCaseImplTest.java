package org.fiap.framesextractor.application.usecase;

import org.fiap.framesextractor.application.port.driven.FrameExtractorPort;
import org.fiap.framesextractor.application.port.driven.FrameStoragePort;
import org.fiap.framesextractor.application.port.driven.JobNotificationPort;
import org.fiap.framesextractor.domain.confs.FramesProperties;
import org.fiap.framesextractor.domain.exception.StorageException;
import org.fiap.framesextractor.domain.model.AppUser;
import org.fiap.framesextractor.domain.model.Job;
import org.fiap.framesextractor.domain.model.JobStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ExtractFramesUseCaseImplTest {

    @Mock
    private FrameStoragePort frameStoragePort;

    @Mock
    private JobNotificationPort jobNotificationPort;

    @Mock
    private FrameExtractorPort frameExtractorPort;

    @Mock
    private FramesProperties framesProperties;

    @Mock
    private Process mockProcess;

    @InjectMocks
    private ExtractFramesUseCaseImpl extractFramesUseCase;

    private Job jobExemplo;
    private Path caminhoVideoExemplo;

    @BeforeEach
    void configurar() {
        UUID jobId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        AppUser usuario = AppUser.builder().id(userId).email("teste@exemplo.com").build();

        jobExemplo = Job.builder()
                .id(jobId)
                .user(usuario)
                .sourceObject("s3://video-frames/videos/video_teste.mp4")
                .status(JobStatus.RECEIVED)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();

        caminhoVideoExemplo = Paths.get("/tmp/fake-video.mp4");
    }

    @Test
    void deveExtrairFramesComSucesso() throws Exception {
        when(framesProperties.fps()).thenReturn(5);
        when(framesProperties.scale()).thenReturn(640);
        when(framesProperties.maxFrames()).thenReturn(500);
        when(frameStoragePort.downloadVideoToTempFile(anyString(), anyString())).thenReturn(caminhoVideoExemplo);
        when(frameStoragePort.uploadFramesZip(any(InputStream.class), anyString(), anyString()))
                .thenReturn("s3://video-frames/zips/" + jobExemplo.getId() + ".zip");

        InputStream fakeFrameStream = criarStreamMjpegDeUmFrame();
        InputStream fakeErrorStream = new ByteArrayInputStream(new byte[0]);

        when(frameExtractorPort.extract(any(Path.class)))
                .thenReturn(new FrameExtractorPort.ExtractedFrameStream(fakeFrameStream, fakeErrorStream, mockProcess));

        when(mockProcess.waitFor()).thenReturn(0);

        extractFramesUseCase.extractFrames(jobExemplo);

        verify(frameStoragePort).downloadVideoToTempFile(eq(jobExemplo.getSourceObject()), eq(jobExemplo.getId().toString()));
        verify(frameStoragePort).uploadFramesZip(any(InputStream.class), eq("zips/" + jobExemplo.getId() + ".zip"), eq(jobExemplo.getId().toString()));
        verify(jobNotificationPort).notifyJobCompleted(argThat(job ->
                job.getStatus() == JobStatus.COMPLETED &&
                        job.getResultObject().equals("s3://video-frames/zips/" + jobExemplo.getId() + ".zip")
        ));
    }

    @Test
    void deveNotificarFalhaQuandoDownloadDoVideoFalhar() {
        when(frameStoragePort.downloadVideoToTempFile(anyString(), anyString()))
                .thenThrow(new StorageException("Falha no download do S3"));

        extractFramesUseCase.extractFrames(jobExemplo);

        verify(jobNotificationPort).notifyJobFailed(argThat(job ->
                job.getStatus() == JobStatus.FAILED &&
                        job.getErrorMsg().contains("Falha no download do S3")
        ));
        verify(frameExtractorPort, never()).extract(any());
        verify(frameStoragePort, never()).uploadFramesZip(any(), any(), any());
    }

    private InputStream criarStreamMjpegDeUmFrame() throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        baos.write(new byte[]{(byte) 0xFF, (byte) 0xD8});
        baos.write("fake-jpeg-data".getBytes());
        baos.write(new byte[]{(byte) 0xFF, (byte) 0xD9});
        return new ByteArrayInputStream(baos.toByteArray());
    }
}

