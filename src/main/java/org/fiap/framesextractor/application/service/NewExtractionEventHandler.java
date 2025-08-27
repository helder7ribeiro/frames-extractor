package org.fiap.framesextractor.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.fiap.framesextractor.application.port.driven.JobCompleted;
import org.fiap.framesextractor.application.port.driver.JobVideoReceivedHandler;
import org.fiap.framesextractor.domain.model.Job;
import org.fiap.framesextractor.domain.model.JobStatus;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class NewExtractionEventHandler implements JobVideoReceivedHandler {

    private final FrameExtractUseCase frameExtractUseCase;
    private final JobCompleted jobCompleted;

    @Override
    public void handle(Job job) throws Exception {
        log.info("Received job: " + job);
        String result = frameExtractUseCase.extractAndPublishZipFromS3(job.getSourceObject());
        job.setResultObject(result);
        job.setStatus(JobStatus.COMPLETED);
        jobCompleted.jobCompleted(job);
    }



}
