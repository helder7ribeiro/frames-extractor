//package org.fiap.framesextractor.infrastructure.adapter.storage;
//
//import org.springframework.boot.context.properties.ConfigurationProperties;
//import org.springframework.context.annotation.Configuration;
//
//@Configuration
//@ConfigurationProperties(prefix = "s3")
//public class S3Props {
//    private String bucket;
//    private String prefix;
//
//    public String bucket() { return bucket; }
//    public String prefix() { return (prefix == null) ? "" : prefix; }
//
//    public void setBucket(String bucket) { this.bucket = bucket; }
//    public void setPrefix(String prefix) { this.prefix = prefix; }
//}