package com.sportygroup.betting.eventconsumer.consumer;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.sportygroup.betting.common.InvalidMessageException;
import com.sportygroup.betting.common.event.EventOutcome;
import com.sportygroup.betting.eventconsumer.service.BetMatchingService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
public class EventOutcomeConsumer {
    public static final String LISTENER_ID = "event-outcomes-listener";
    private static final Logger log = LoggerFactory.getLogger(EventOutcomeConsumer.class);

    private final BetMatchingService matching;
    private final ObjectReader reader;

    public EventOutcomeConsumer(BetMatchingService matching, ObjectMapper mapper) {
        this.matching = matching;
        this.reader = mapper.readerFor(EventOutcome.class)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT);
    }

    @KafkaListener(id = LISTENER_ID, idIsGroup = false,
            topics = "event-outcomes", autoStartup = "false")
    public void consume(ConsumerRecord<byte[], byte[]> record) {
        if (record.value() == null) {
            throw new InvalidMessageException("Missing event outcome payload");
        }
        EventOutcome outcome;
        try {
            outcome = reader.readValue(record.value());
        } catch (IOException ex) {
            throw new InvalidMessageException("Invalid event outcome JSON", ex);
        }
        log.info("Processing eventId={} topic={} partition={} offset={}",
                outcome == null ? null : outcome.eventId(), record.topic(), record.partition(), record.offset());
        matching.process(outcome);
    }
}
