package org.fiap.framesextractor.application.port.driven;

import java.io.InputStream;
import java.nio.file.Path;

public interface FrameStoragePort {

    Path downloadVideoToTempFile(String sourceUri, String correlationId);

    String uploadFramesZip(InputStream inputStream, String destinationKey, String correlationId);
}
