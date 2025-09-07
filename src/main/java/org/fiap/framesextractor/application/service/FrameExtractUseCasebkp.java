//package org.fiap.framesextractor.application.service;
//
//import lombok.RequiredArgsConstructor;
//import lombok.extern.slf4j.Slf4j;
//import org.fiap.framesextractor.domain.confs.FramesProperties;
//import org.springframework.stereotype.Service;
//import org.springframework.web.multipart.MultipartFile;
//import software.amazon.awssdk.core.sync.RequestBody;
//import software.amazon.awssdk.services.s3.S3Client;
//import software.amazon.awssdk.services.s3.model.*;
//
//import java.io.*;
//import java.nio.file.Files;
//import java.nio.file.Path;
//import java.util.ArrayList;
//import java.util.List;
//import java.util.UUID;
//import java.util.concurrent.ExecutorService;
//import java.util.concurrent.Executors;
//import java.util.concurrent.Future;
//import java.util.concurrent.TimeUnit;
//import java.util.zip.Deflater;
//import java.util.zip.ZipEntry;
//import java.util.zip.ZipOutputStream;
//
//@Slf4j
//@Service
//@RequiredArgsConstructor
//public class FrameExtractUseCasebkp {
//
//    private final FramesProperties props;   // fps, scale, maxFrames, timeout...
//    private final S3Client s3;              // AWS SDK v2
//    private final SqsPublisher sqsPublisher;
//
//
//
//    // Regra do S3 exige >= 5MB por parte no multipart upload (usaremos 8MB)
//    private static final int MIN_PART_SIZE = 8 * 1024 * 1024;
//    private static final int PIPE_BUFFER   = 1 * 1024 * 1024;
//
//    private static final String BUCKET     = "video-frames";
//
//    // Frequência de logs
//    private static final int LOG_EVERY_FRAMES = 10; // log a cada 10 frames
//
//    /**
//     * Recebe um vídeo, extrai frames via FFmpeg (MJPEG), compacta em ZIP on-the-fly
//     * e faz upload multipart do ZIP para o S3; ao final, publica no SQS que o ZIP está pronto.
//     */
//    public void extractAndPublishZip(MultipartFile video) throws Exception {
//
//        final String corr = UUID.randomUUID().toString();
//
//
//        final String key = "zips/" + corr + ".zip";
//        log.info("Iniciando extração: corr={}, BUCKET={}, key={}, fps={}, scale={}, maxFrames={}",
//                corr, BUCKET, key, props.fps(), props.scale(), props.maxFrames());
//
//        // 0) Salva upload em arquivo temporário para permitir SEEK do demuxer MP4
//        Path tempInput = null;
//        try {
//            tempInput = Files.createTempFile("frames-extractor-" + corr + "-", ".upload");
//            long written = saveMultipartToTemp(video, tempInput);
//            log.info("Upload salvo em arquivo temporário ({} bytes) em {}", written, tempInput);
//
//            // 1) Inicia o FFmpeg lendo do ARQUIVO (não pipe)
//            Process ff = startFfmpegFromFile(props.fps(), props.scale(), tempInput.toString());
//
//            // 2) Pipe entre o ZIP (produtor) e o uploader do S3 (consumidor)
//            final PipedOutputStream pos = new PipedOutputStream();
//            final PipedInputStream  pis = new PipedInputStream(pos, PIPE_BUFFER);
//
//            ExecutorService ex = Executors.newFixedThreadPool(4);
//
//            // 3) Drena o stderr (sem misturar com stdout)
//            Future<String> errFuture = drainStderrAsync(ff, ex);
//
//            // 4) Começa a empacotar os frames que saem do FFmpeg imediatamente
//            Future<Integer> zipFuture = ex.submit(() -> zipFramesFrom(ff.getInputStream(), pos, corr));
//
//            // 5) Começa o upload multipart lendo do pipe
//            Future<String> upFuture  = ex.submit(() -> multipartUploadFrom(pis, BUCKET, key, corr));
//
//            int frameCount = 0;
//            String eTag = null;
//            String fferr = "";
//
//            try {
//                // Aguarda término do zip e upload
//                frameCount = zipFuture.get();   // quantos frames foram zipados
//                eTag       = upFuture.get();    // eTag do objeto final
//
//                int exit = ff.waitFor();
//                fferr = safeGet(errFuture);
//                if (exit != 0) {
//                    log.warn("FFmpeg exited with code {}. stderr:\n{}", exit, fferr);
//                }
//
//                log.info("ZIP pronto: s3://{}/{} (frames={}, eTag={})", BUCKET, key, frameCount, eTag);
//
//                if (frameCount == 0) {
//                    // ajudar a depurar quando vier 0 frames
//                    log.warn("Nenhum frame extraído (corr={}). Verifique codec/arquivo. " +
//                                    "Sugestões: usar arquivo com faststart (moov no início) ou reduzir filtros (fps=1, scale=320). " +
//                                    "STDERR do ffmpeg:\n{}",
//                            corr, fferr);
//                }
//            } finally {
//                ex.shutdownNow();
//                try { pos.close(); } catch (IOException ignore) {}
//                try { pis.close(); } catch (IOException ignore) {}
//            }
//        } finally {
//            // 7) Limpa o arquivo temporário
//            if (tempInput != null) {
//                try {
//                    Files.deleteIfExists(tempInput);
//                    log.info("Arquivo temporário removido: {}", tempInput);
//                } catch (IOException e) {
//                    log.warn("Falha ao remover temp file {}: {}", tempInput, e.getMessage());
//                }
//            }
//        }
//    }
//
//    /** Salva o MultipartFile no disco para permitir SEEK do demuxer MP4. */
//    private long saveMultipartToTemp(MultipartFile video, Path path) throws IOException {
//        long t0 = System.nanoTime();
//        long total = 0L;
//        try (InputStream in = video.getInputStream();
//             OutputStream out = Files.newOutputStream(path)) {
//            byte[] buf = new byte[512 * 1024];
//            int r;
//            while ((r = in.read(buf)) != -1) {
//                out.write(buf, 0, r);
//                total += r;
//            }
//        }
//        long dtMs = (System.nanoTime() - t0) / 1_000_000;
//        log.info("Gravação do upload concluída: {} bytes em {} ms", total, dtMs);
//        return total;
//    }
//
//    /** Inicia o FFmpeg lendo de um arquivo (permite seek em MP4/MOV com moov no fim). */
//    private Process startFfmpegFromFile(int fps, int scale, String inputPath) throws IOException {
//        String[] cmd = {
//                "ffmpeg",
//                "-hide_banner", "-loglevel", "error",
//                "-i", inputPath,
//                // Se tiver problema de detecção, você pode aumentar probe/analyze:
//                // "-probesize", "100M", "-analyzeduration", "100M",
//                "-vf", "fps=" + fps + ",scale=" + scale + ":-1",
//                "-f", "image2pipe",
//                "-vcodec", "mjpeg",
//                "pipe:1"
//        };
//        ProcessBuilder pb = new ProcessBuilder(cmd);
//        // IMPORTANTE: não misturar stderr com stdout — stdout é o MJPEG
//        // pb.redirectErrorStream(true); // NÃO faça isto
//        return pb.start();
//    }
//
//    /** Drena o stderr do ffmpeg para evitar deadlock e retorna o conteúdo para diagnóstico. */
//    private Future<String> drainStderrAsync(Process ff, ExecutorService ex) {
//        return ex.submit(() -> {
//            try (BufferedReader br = new BufferedReader(new InputStreamReader(ff.getErrorStream()))) {
//                StringBuilder sb = new StringBuilder();
//                String line;
//                while ((line = br.readLine()) != null) sb.append(line).append('\n');
//                return sb.toString();
//            }
//        });
//    }
//
//    /**
//     * Lê MJPEG (SOI..EOI) do ffmpeg, adiciona cada frame como entry no ZIP e escreve no 'pos'.
//     * Faz logs de progresso a cada LOG_EVERY_FRAMES frames.
//     */
//    private int zipFramesFrom(InputStream mjpeg, OutputStream pos, String corr) throws IOException {
//        final byte SOI1 = (byte) 0xFF, SOI2 = (byte) 0xD8;
//        final byte EOI1 = (byte) 0xFF, EOI2 = (byte) 0xD9;
//
//        int frames = 0;
//        long t0 = System.nanoTime();
//
//        try (ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(pos))) {
//            zos.setLevel(Deflater.DEFAULT_COMPRESSION);
//
//            ByteArrayOutputStream current = null;
//            int prev = -1;
//            int b;
//
//            while ((b = mjpeg.read()) != -1) {
//                byte by = (byte) b;
//
//                // Início de imagem (SOI)
//                if (prev == (SOI1 & 0xFF) && by == SOI2) {
//                    current = new ByteArrayOutputStream(64 * 1024);
//                    current.write(SOI1);
//                    current.write(SOI2);
//                } else if (current != null) {
//                    current.write(by);
//                    // Fim de imagem (EOI)
//                    if (prev == (EOI1 & 0xFF) && by == EOI2) {
//                        byte[] jpeg = current.toByteArray();
//                        String name = "frame_" + String.format("%06d", ++frames) + ".jpg";
//                        ZipEntry entry = new ZipEntry(name);
//                        zos.putNextEntry(entry);
//                        zos.write(jpeg);
//                        zos.closeEntry();
//                        current = null;
//
//                        if (frames % LOG_EVERY_FRAMES == 0) {
//                            long dtMs = (System.nanoTime() - t0) / 1_000_000;
//                            log.info("Progresso ZIP (corr={}): {} frames adicionados em {} ms", corr, frames, dtMs);
//                        }
//
//                        if (frames >= props.maxFrames()) {
//                            log.info("maxFrames={} atingido; finalizando ZIP (corr={}).", props.maxFrames(), corr);
//                            break;
//                        }
//                    }
//                }
//                prev = b;
//            }
//            zos.finish(); // escreve o central directory
//            long dtMs = (System.nanoTime() - t0) / 1_000_000;
//            log.info("ZIP finalizado (corr={}): {} frames, {} ms", corr, frames, dtMs);
//            return frames;
//        }
//    }
//
//    /**
//     * Faz upload multipart do ZIP lido de 'in' para s3://bucket/key.
//     * Loga cada parte enviada e um resumo ao final.
//     */
//    private String multipartUploadFrom(InputStream in, String bucket, String key, String corr) {
//        String uploadId = null;
//        long totalBytes = 0L;
//        long t0 = System.nanoTime();
//        int partCount = 0;
//
//        try {
//            CreateMultipartUploadResponse create = s3.createMultipartUpload(
//                    CreateMultipartUploadRequest.builder()
//                            .bucket(bucket)
//                            .key(key)
//                            .contentType("application/zip")
//                            .build()
//            );
//            uploadId = create.uploadId();
//
//            List<CompletedPart> parts = new ArrayList<>();
//            byte[] buf = new byte[MIN_PART_SIZE];
//            int filled = 0, read, partNumber = 1;
//
//            while ((read = in.read(buf, filled, buf.length - filled)) != -1) {
//                filled += read;
//                if (filled == buf.length) {
//                    String etag = uploadPart(bucket, key, uploadId, partNumber, buf, filled);
//                    parts.add(CompletedPart.builder().partNumber(partNumber).eTag(etag).build());
//                    totalBytes += filled;
//                    partCount++;
//                    log.info("Upload progresso (corr={}): parte {} enviada ({} bytes), total={} bytes",
//                            corr, partNumber, filled, totalBytes);
//                    partNumber++;
//                    filled = 0;
//                }
//            }
//
//            if (filled > 0) {
//                byte[] last = new byte[filled];
//                System.arraycopy(buf, 0, last, 0, filled);
//                String etag = uploadPart(bucket, key, uploadId, partNumber, last, filled);
//                parts.add(CompletedPart.builder().partNumber(partNumber).eTag(etag).build());
//                totalBytes += filled;
//                partCount++;
//                log.info("Upload progresso (corr={}): parte {} enviada ({} bytes), total={} bytes",
//                        corr, partNumber, filled, totalBytes);
//            }
//
//            CompleteMultipartUploadResponse comp = s3.completeMultipartUpload(
//                    CompleteMultipartUploadRequest.builder()
//                            .bucket(bucket)
//                            .key(key)
//                            .uploadId(uploadId)
//                            .multipartUpload(CompletedMultipartUpload.builder().parts(parts).build())
//                            .build()
//            );
//
//            long dtMs = (System.nanoTime() - t0) / 1_000_000;
//            log.info("Upload completo (corr={}): {} partes, {} bytes em {} ms para s3://{}/{}",
//                    corr, partCount, totalBytes, dtMs, bucket, key);
//
//            return comp.eTag();
//
//        } catch (Exception e) {
//            if (uploadId != null) {
//                try {
//                    s3.abortMultipartUpload(AbortMultipartUploadRequest.builder()
//                            .bucket(bucket).key(key).uploadId(uploadId).build());
//                } catch (Exception ignore) {}
//            }
//            throw new RuntimeException("Falha no multipart upload do ZIP (corr=" + corr + ")", e);
//        }
//    }
//
//    private String uploadPart(String bucket, String key, String uploadId, int partNumber, byte[] data, int len) {
//        UploadPartResponse resp = s3.uploadPart(
//                UploadPartRequest.builder()
//                        .bucket(bucket)
//                        .key(key)
//                        .uploadId(uploadId)
//                        .partNumber(partNumber)
//                        .contentLength((long) len)
//                        .build(),
//                RequestBody.fromBytes(data)
//        );
//        return resp.eTag();
//    }
//
//    private static String safeGet(Future<String> f) {
//        try {
//            return f.get(100, TimeUnit.MILLISECONDS);
//        } catch (Exception e) {
//            return "";
//        }
//    }
//}
