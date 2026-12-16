package com.sportygroup.betting.api.service;

import com.sportygroup.betting.api.dto.EventOutcomeRequest;
import com.sportygroup.betting.common.event.EventOutcome;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

@Service
public class EventOutcomeService {

    private static final Logger log = LoggerFactory.getLogger(EventOutcomeService.class);
    private static final String TOPIC = "event-outcomes";

    private final KafkaTemplate<String, EventOutcome> kafkaTemplate;

    public EventOutcomeService(
            KafkaTemplate<String, EventOutcome> kafkaTemplate
    ) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public void publishOutcome(EventOutcomeRequest request) {

        EventOutcome outcome = new EventOutcome(
                request.eventId(),
                request.eventName(),
                request.eventWinnerId()
        );

        try {
            kafkaTemplate.send(
                    TOPIC,
                    String.valueOf(outcome.eventId()),
                    outcome
            ).get(5, TimeUnit.SECONDS);

        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new EventPublicationException(
                    "Interrupted while publishing event outcome", ex
            );

        } catch (Exception ex) {
            log.warn("Unable to confirm Kafka publication for event {}", outcome.eventId(), ex);
            throw new EventPublicationException(
                    "Unable to publish event outcome to Kafka", ex
            );
        }
    }
}
