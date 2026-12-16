package com.sportygroup.betting.eventconsumer;

import com.sportygroup.betting.persistence.config.PersistenceConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

@SpringBootApplication(scanBasePackages = "com.sportygroup.betting")
@Import(PersistenceConfiguration.class)
public class BettingEventConsumerApplication {
    public static void main(String[] args) {
        SpringApplication.run(BettingEventConsumerApplication.class, args);
    }
}
