package org.fiap.framesextractor.domain.confs;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@Data
@ConfigurationProperties(prefix = "frames")
public class FramesProperties {
    private String topic;
    private int fps;
    private int scale;
    private int maxFrames;
    private int timeoutSeconds;
    private String videoBucket;

    public String topic() { return topic; }
    public int fps() { return fps; }
    public int scale() { return scale; }
    public int maxFrames() { return maxFrames; }
    public int timeout() { return timeoutSeconds; }


}