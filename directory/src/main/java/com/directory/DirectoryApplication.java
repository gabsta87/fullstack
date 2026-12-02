package com.directory;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Annotated phone directory: advertisers rate the phone numbers of their clients, for their safety.
 * Only the Venus backend calls this service (server-to-server key); browsers never reach it.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class DirectoryApplication {
    public static void main(String[] args) {
        SpringApplication.run(DirectoryApplication.class, args);
    }
}
