package org.fiap.framesextractor.application.port.driver;


import org.fiap.framesextractor.domain.model.Job;

public interface JobVideoReceivedHandler {
    void handle(Job event) throws Exception;
}
