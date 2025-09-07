package org.fiap.framesextractor.domain.confs;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "frames")
public class FramesProperties {
    private String topic;
    private int fps;
    private int scale;
    private int maxFrames;
    private int timeoutSeconds;
    private String queueUrl;

    public String topic() { return topic; }
    public int fps() { return fps; }
    public int scale() { return scale; }
    public int maxFrames() { return maxFrames; }
    public int timeout() { return timeoutSeconds; }

    public void setTopic(String topic) { this.topic = topic; }
    public void setFps(int fps) { this.fps = fps; }
    public void setScale(int scale) { this.scale = scale; }
    public void setMaxFrames(int maxFrames) { this.maxFrames = maxFrames; }
    public void setTimeoutSeconds(int timeoutSeconds) { this.timeoutSeconds = timeoutSeconds; }

    public String getQueueUrl() {
        return queueUrl;
    }

    public void setQueueUrl(String queueUrl) {
        this.queueUrl = queueUrl;
    }
}