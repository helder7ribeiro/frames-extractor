package org.fiap.framesextractor.application.port.driven;

import java.io.InputStream;
import java.nio.file.Path;

public interface FrameExtractorPort {

    record ExtractedFrameStream(
            InputStream frameStream,
            InputStream errorStream,
            Process process
    ) {
    }

    ExtractedFrameStream extract(Path videoPath);
}
