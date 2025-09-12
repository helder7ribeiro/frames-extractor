package org.fiap.framesextractor.infrastructure.adapter.process;

import lombok.RequiredArgsConstructor;
import org.fiap.framesextractor.application.port.driven.FrameExtractorPort;
import org.fiap.framesextractor.domain.confs.FramesProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;

@Component
@RequiredArgsConstructor
public class FfmpegFrameExtractorAdapter implements FrameExtractorPort {

    private final FramesProperties props;

    @Override
    public ExtractedFrameStream extract(Path videoPath) {
        String[] cmd = {
                "ffmpeg",
                "-hide_banner", "-loglevel", "error",
                "-i", videoPath.toString(),
                "-vf", "fps=" + props.fps() + ",scale=" + props.scale() + ":-1",
                "-f", "image2pipe",
                "-vcodec", "mjpeg",
                "pipe:1"
        };
        try {
            Process process = new ProcessBuilder(cmd).start();
            return new ExtractedFrameStream(process.getInputStream(), process.getErrorStream(), process);
        } catch (IOException e) {
            throw new RuntimeException("Falha ao iniciar o processo FFmpeg", e);
        }
    }
}
