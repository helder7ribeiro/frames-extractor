package org.fiap.framesextractor.application.usecase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.fiap.framesextractor.application.port.driven.FrameExtractorPort;
import org.fiap.framesextractor.application.port.driven.FrameStoragePort;
import org.fiap.framesextractor.application.port.driven.JobNotificationPort;
import org.fiap.framesextractor.application.port.driver.ExtractFramesUseCase;
import org.fiap.framesextractor.domain.confs.FramesProperties;
import org.fiap.framesextractor.domain.model.Job;
import org.fiap.framesextractor.domain.model.JobStatus;
import org.springframework.stereotype.Service;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Slf4j
@Service
@RequiredArgsConstructor
public class ExtractFramesUseCaseImpl implements ExtractFramesUseCase {

    private final FrameStoragePort frameStoragePort;
    private final JobNotificationPort jobNotificationPort;
    private final FrameExtractorPort frameExtractorPort;
    private final FramesProperties props;

    private static final int PIPE_BUFFER = 1024 * 1024;
    private static final int LOG_EVERY_FRAMES = 10;

    @Override
    public void extractFrames(Job job) {
        final String correlationId = job.getId() != null ? job.getId().toString() : UUID.randomUUID().toString();
        final String outKey = "zips/" + correlationId + ".zip";

        log.info("Iniciando extração: corrId={}, source={}, outKey={}, fps={}, scale={}, maxFrames={}",
                correlationId, job.getSourceObject(), outKey, props.fps(), props.scale(), props.maxFrames());

        job.setStatus(JobStatus.PROCESSING);

        Path tempInput = null;
        ExecutorService executor = null;

        try {
            tempInput = frameStoragePort.downloadVideoToTempFile(job.getSourceObject(), correlationId);

            FrameExtractorPort.ExtractedFrameStream streams = frameExtractorPort.extract(tempInput);
            Process ff = streams.process();

            final PipedOutputStream pos = new PipedOutputStream();
            final PipedInputStream pis = new PipedInputStream(pos, PIPE_BUFFER);

            executor = Executors.newFixedThreadPool(3);

            Future<String> errFuture = drainStreamAsync(streams.errorStream(), executor);
            Future<Integer> zipFuture = executor.submit(() -> zipFramesFrom(streams.frameStream(), pos, correlationId));
            Future<String> uploadFuture = executor.submit(() -> frameStoragePort.uploadFramesZip(pis, outKey, correlationId));

            int frameCount = zipFuture.get();
            String resultUri = uploadFuture.get();

            int exitCode = ff.waitFor();
            String ffmpegErrorLog = safeGet(errFuture);
            if (exitCode != 0) {
                log.warn("FFmpeg finalizou com código {}. Stderr:\n{}", exitCode, ffmpegErrorLog);
            }

            if (frameCount == 0) {
                throw new IOException("Nenhum frame foi extraído. Verifique o arquivo de vídeo e os logs do FFmpeg: " + ffmpegErrorLog);
            }

            log.info("Extração concluída para corrId={}: {} frames extraídos. Resultado: {}", correlationId, frameCount, resultUri);

            job.setStatus(JobStatus.COMPLETED);
            job.setResultObject(resultUri);
            jobNotificationPort.notifyJobCompleted(job);

        } catch (Exception e) {
            log.error("Falha ao processar job com corrId={}: {}", correlationId, e.getMessage(), e);
            job.setStatus(JobStatus.FAILED);
            job.setErrorMsg(e.getMessage());
            jobNotificationPort.notifyJobFailed(job);
        } finally {
            if (executor != null) executor.shutdownNow();
            if (tempInput != null) {
                try {
                    Files.deleteIfExists(tempInput);
                } catch (IOException e) {
                    log.warn("Não foi possível remover o arquivo temporário {}: {}", tempInput, e.getMessage());
                }
            }
        }
    }

    private Future<String> drainStreamAsync(InputStream stream, ExecutorService ex) {
        return ex.submit(() -> {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(stream))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line).append('\n');
                return sb.toString();
            }
        });
    }

    private int zipFramesFrom(InputStream mjpeg, PipedOutputStream pos, String corr) throws IOException {
        final byte SOI1 = (byte) 0xFF, SOI2 = (byte) 0xD8;
        final byte EOI1 = (byte) 0xFF, EOI2 = (byte) 0xD9;
        int frames = 0;
        long t0 = System.nanoTime();

        try (pos; ZipOutputStream zos = new ZipOutputStream(pos)) {
            zos.setLevel(Deflater.DEFAULT_COMPRESSION);
            ByteArrayOutputStream currentFrame = null;
            int prev = -1, b;

            while ((b = mjpeg.read()) != -1) {
                byte by = (byte) b;
                if (prev == (SOI1 & 0xFF) && by == SOI2) {
                    currentFrame = new ByteArrayOutputStream(64 * 1024);
                    currentFrame.write(SOI1);
                    currentFrame.write(SOI2);
                } else if (currentFrame != null) {
                    currentFrame.write(by);
                    if (prev == (EOI1 & 0xFF) && by == EOI2) {
                        ZipEntry entry = new ZipEntry("frame_" + String.format("%06d", ++frames) + ".jpg");
                        zos.putNextEntry(entry);
                        zos.write(currentFrame.toByteArray());
                        zos.closeEntry();
                        currentFrame = null;

                        if (frames % LOG_EVERY_FRAMES == 0) {
                            long dtMs = (System.nanoTime() - t0) / 1_000_000;
                            log.info("Progresso ZIP (corr={}): {} frames em {} ms", corr, frames, dtMs);
                        }
                        if (frames >= props.maxFrames()) {
                            log.warn("maxFrames={} atingido. Finalizando extração para corr={}.", props.maxFrames(), corr);
                            break;
                        }
                    }
                }
                prev = b;
            }
            zos.finish();
            long dtMs = (System.nanoTime() - t0) / 1_000_000;
            log.info("ZIP finalizado (corr={}): {} frames em {} ms", corr, frames, dtMs);
            return frames;
        }
    }

    private static String safeGet(Future<String> f) {
        try {
            return f.get(100, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            return "Falha ao obter logs de erro do FFmpeg: " + e.getMessage();
        }
    }
}
