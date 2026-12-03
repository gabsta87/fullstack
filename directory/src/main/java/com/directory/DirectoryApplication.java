package com.directory;

import com.directory.service.PairingService;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Annotated phone directory: advertisers rate the phone numbers of their clients, for their safety.
 * Only the Venus backend calls this service (server-to-server key); browsers never reach it.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class DirectoryApplication {

    /** One-shot command, run inside the container: {@code java -jar app.jar reset-pairing}. */
    static final String RESET_PAIRING = "reset-pairing";

    public static void main(String[] args) {
        if (args.length > 0 && RESET_PAIRING.equals(args[0])) {
            resetPairing();
            return;
        }
        SpringApplication.run(DirectoryApplication.class, args);
    }

    /** Forgets the paired Venus without a web server, then exits: restart the service to get a new code. */
    private static void resetPairing() {
        ConfigurableApplicationContext context = new SpringApplicationBuilder(DirectoryApplication.class)
                .web(WebApplicationType.NONE)
                .properties("directory.reset-command=true")
                .run();
        context.getBean(PairingService.class).reset();
        LoggerFactory.getLogger(DirectoryApplication.class)
                .info("PAIRING reset done: restart the directory (docker restart directory) to get a new code");
        System.exit(SpringApplication.exit(context));
    }
}
