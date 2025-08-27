package org.fiap.framesextractor.domain.confs;

import java.time.Instant;
import java.util.UUID;

/**
 * Payload publicado pelo produtor:
 * {
 *   "type": "JOB_VIDEO_RECEIVED",
 *   "occurredAt": "2025-08-23T18:20:00Z",
 *   "jobId": "uuid",
 *   "userId": "uuid",
 *   "sourceObject": "s3://bucket/key",
 *   "status": "RECEIVED"
 * }
 */
public record JobVideoReceivedEvent(
        String type,
        Instant occurredAt,
        UUID jobId,
        UUID userId,
        String sourceObject,
        String status
) {}
