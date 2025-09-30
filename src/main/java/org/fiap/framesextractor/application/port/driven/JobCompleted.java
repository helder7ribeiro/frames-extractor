package org.fiap.framesextractor.application.port.driven;


import org.fiap.framesextractor.domain.model.Job;

public interface JobCompleted {

    void jobCompleted(Job saved);
}
