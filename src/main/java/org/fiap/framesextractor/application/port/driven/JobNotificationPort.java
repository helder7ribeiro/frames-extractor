package org.fiap.framesextractor.application.port.driven;

import org.fiap.framesextractor.domain.model.Job;

public interface JobNotificationPort {

    void notifyJobCompleted(Job job);

    void notifyJobFailed(Job job);
}
