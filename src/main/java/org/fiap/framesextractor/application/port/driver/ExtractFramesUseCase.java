package org.fiap.framesextractor.application.port.driver;

import org.fiap.framesextractor.domain.model.Job;

public interface ExtractFramesUseCase {

    void extractFrames(Job job);
}
