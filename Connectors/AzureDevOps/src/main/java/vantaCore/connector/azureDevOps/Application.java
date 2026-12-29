package vantaCore.connector.azureDevOps;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;
import vantaCore.connector.azureDevOps.event.EventConsumer;

@SpringBootApplication
public class Application {

    private static final Logger log = LoggerFactory.getLogger(Application.class);

    public static void main(String[] args) {
        ConfigurableApplicationContext context = SpringApplication.run(Application.class, args);
        if (!context.getBean(MirrorStarter.class).isReadyToFollow()) {
            System.exit(SpringApplication.exit(context));
        }
        try {
            // returns when the application is asked to stop, which is then already going on
            context.getBean(EventConsumer.class).consume();
        } catch (RuntimeException exception) {
            log.error("The mirror stopped following the events", exception);
            System.exit(1);
        }
    }
}
