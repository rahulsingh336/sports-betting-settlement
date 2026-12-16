package com.sportygroup.betting.eventconsumer.config;

import com.sportygroup.betting.common.InvalidMessageException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.RetryListener;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
public class KafkaRecoveryConfiguration {
    private static final Logger log = LoggerFactory.getLogger(KafkaRecoveryConfiguration.class);

    @Bean
    public DefaultErrorHandler outcomeErrorHandler(KafkaTemplate<Object, Object> template,
            @Value("${outcomes.retry.interval-ms}") long interval,
            @Value("${outcomes.retry.max-retries}") long retries) {
        if (interval < 0 || retries < 0) {
            throw new IllegalArgumentException("Retry interval and retry count must be nonnegative");
        }
        var recoverer = new DeadLetterPublishingRecoverer(template,
                (record, failure) -> new TopicPartition("event-outcomes.DLT", record.partition()));
        // Never fall back to an arbitrary partition if the DLT was provisioned incorrectly.
        recoverer.setVerifyPartition(false);
        recoverer.setFailIfSendResultIsError(true);

        var handler = new DefaultErrorHandler(recoverer, new FixedBackOff(interval, retries));
        handler.addNotRetryableExceptions(InvalidMessageException.class);
        handler.setResetStateOnExceptionChange(false);
        handler.setRetryListeners(new RetryListener() {
            @Override
            public void failedDelivery(ConsumerRecord<?, ?> record, Exception ex, int attempt) {
                log.warn("Outcome failure topic={} partition={} offset={} attempt={} cause={}",
                        record.topic(), record.partition(), record.offset(), attempt,
                        ex.getCause() == null ? ex.getClass().getSimpleName() : ex.getCause().getClass().getSimpleName());
            }

            @Override
            public void recovered(ConsumerRecord<?, ?> record, Exception ex) {
                log.warn("Recovered to event-outcomes.DLT partition={} sourceOffset={}",
                        record.partition(), record.offset());
            }

            @Override
            public void recoveryFailed(ConsumerRecord<?, ?> record, Exception original, Exception failure) {
                log.error("DLT publication failed partition={} sourceOffset={}",
                        record.partition(), record.offset(), failure);
            }
        });
        return handler;
    }
}
