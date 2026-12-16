package com.sportygroup.betting.eventconsumer.config;

import com.sportygroup.betting.eventconsumer.consumer.EventOutcomeConsumer;
import com.sportygroup.betting.persistence.entity.Bet;
import com.sportygroup.betting.persistence.repository.BetRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;

@Configuration
public class BetDataInitializer {

    private static final Logger log = LoggerFactory.getLogger(BetDataInitializer.class);

    @Bean
    public CommandLineRunner initializeBets(BetRepository repository, TransactionTemplate transactions,
                                            KafkaListenerEndpointRegistry registry) {
        return args -> {
            transactions.executeWithoutResult(tx -> {
                if (repository.count() == 0) {
                    repository.saveAll(List.of(
                            new Bet(101L, 1001L, 1L, 10L, new BigDecimal("500.00")),
                            new Bet(102L, 1001L, 1L, 20L, new BigDecimal("1000.00")),
                            new Bet(103L, 1001L, 1L, 10L, new BigDecimal("750.00")),
                            new Bet(104L, 1002L, 1L, 30L, new BigDecimal("250.00"))
                    ));
                }
            });

            // Existing records can be delivered as soon as the container starts.
            var listener = registry.getListenerContainer(EventOutcomeConsumer.LISTENER_ID);
            if (listener == null) {
                throw new IllegalStateException("Outcome listener was not registered");
            }
            listener.start();
            if (!listener.isRunning()) {
                throw new IllegalStateException("Outcome listener failed to start");
            }
            log.info("Bet database initialized and Kafka listener started");
        };
    }
}
